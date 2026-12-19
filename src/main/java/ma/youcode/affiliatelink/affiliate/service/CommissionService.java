package ma.youcode.affiliatelink.affiliate.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.dto.CommissionDecision;
import ma.youcode.affiliatelink.affiliate.dto.CommissionDecisionRequest;
import ma.youcode.affiliatelink.affiliate.dto.CommissionResponse;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.InvalidRequestException;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US5 - Advertiser validates or refuses a pending commission (F-05, R-26..R-29).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CommissionService {

    private final CommissionRepository commissionRepository;
    private final BudgetService budgetService;
    private final AffiliateMetrics metrics;

    /**
     * Transitions an EN_ATTENTE commission to VALIDEE or REFUSEE.
     * On REFUSER, releases the commission amount back to the campaign budget in the same transaction (R-29).
     * Concurrent decisions on the same commission are rejected via @Version (OptimisticLockingFailureException -> 409).
     */
    @Transactional
    public CommissionResponse decide(Long advertiserId, Long commissionId, CommissionDecisionRequest request) {
        Commission commission = commissionRepository.findById(commissionId)
                .orElseThrow(() -> {
                    log.atWarn()
                            .addKeyValue("event", "commission.decision_rejected")
                            .addKeyValue("reason", "commission_not_found")
                            .addKeyValue("commissionId", commissionId)
                            .addKeyValue("advertiserId", advertiserId)
                            .log("Commission decision rejected: commission not found");
                    return new ResourceNotFoundException("Commission not found");
                });

        if (!commission.getAdvertiserId().equals(advertiserId)) {
            log.atWarn()
                    .addKeyValue("event", "commission.decision_rejected")
                    .addKeyValue("reason", "not_owner")
                    .addKeyValue("commissionId", commissionId)
                    .addKeyValue("advertiserId", advertiserId)
                    .log("Commission decision rejected: advertiser is not owner");
            throw new AccessDeniedException("You do not own this commission");
        }

        if (request.decision() == CommissionDecision.REFUSER
                && (request.motif() == null || request.motif().isBlank())) {
            log.atWarn()
                    .addKeyValue("event", "commission.decision_rejected")
                    .addKeyValue("reason", "missing_motif")
                    .addKeyValue("commissionId", commissionId)
                    .addKeyValue("advertiserId", advertiserId)
                    .log("Commission decision rejected: refusal motif is required");
            throw new InvalidRequestException("motif is required when refusing a commission");
        }

        if (!commission.isPending()) {
            log.atWarn()
                    .addKeyValue("event", "commission.decision_rejected")
                    .addKeyValue("reason", "already_decided")
                    .addKeyValue("commissionId", commissionId)
                    .addKeyValue("advertiserId", advertiserId)
                    .addKeyValue("currentStatus", commission.getStatus())
                    .log("Commission decision rejected: already decided");
            throw new BusinessRuleException("Commission has already been decided");
        }

        if (request.decision() == CommissionDecision.VALIDER) {
            commission.validate();
            metrics.recordCommissionDecision(AffiliateMetrics.CommissionDecision.VALIDEE);
            log.atInfo()
                    .addKeyValue("event", "commission.decided")
                    .addKeyValue("decision", "VALIDEE")
                    .addKeyValue("commissionId", commissionId)
                    .addKeyValue("campaignId", commission.getCampaignId())
                    .addKeyValue("advertiserId", advertiserId)
                    .addKeyValue("publisherId", commission.getPublisherId())
                    .addKeyValue("amount", commission.getAmount())
                    .log("Commission validated");
        } else {
            // Lock order (ADR-0001): ledger row first, then commission row
            budgetService.release(commission.getCampaignId(), commission.getAmount());
            commission.refuse(request.motif().trim());
            metrics.recordCommissionDecision(AffiliateMetrics.CommissionDecision.REFUSEE);
            log.atInfo()
                    .addKeyValue("event", "commission.decided")
                    .addKeyValue("decision", "REFUSEE")
                    .addKeyValue("commissionId", commissionId)
                    .addKeyValue("campaignId", commission.getCampaignId())
                    .addKeyValue("advertiserId", advertiserId)
                    .addKeyValue("publisherId", commission.getPublisherId())
                    .addKeyValue("amount", commission.getAmount())
                    .log("Commission refused and budget released");
        }

        Commission saved = commissionRepository.save(commission);
        return CommissionResponse.from(saved);
    }

    /**
     * US6 - Lists commissions visible to the current user, optionally filtered by status (F-06, R-30..R-33).
     */
    public Page<CommissionResponse> listCommissions(AuthenticatedUser currentUser,
                                                    CommissionStatus status,
                                                    Pageable pageable) {
        Page<Commission> page;
        if (currentUser.role() == Role.PUBLISHER) {
            page = status == null
                    ? commissionRepository.findByPublisherId(currentUser.id(), pageable)
                    : commissionRepository.findByPublisherIdAndStatus(currentUser.id(), status, pageable);
        } else if (currentUser.role() == Role.ADVERTISER) {
            page = status == null
                    ? commissionRepository.findByAdvertiserId(currentUser.id(), pageable)
                    : commissionRepository.findByAdvertiserIdAndStatus(currentUser.id(), status, pageable);
        } else {
            throw new AccessDeniedException("Only publishers and advertisers can list commissions");
        }
        return page.map(CommissionResponse::from);
    }
}
