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

    /**
     * Transitions an EN_ATTENTE commission to VALIDEE or REFUSEE.
     * On REFUSER, releases the commission amount back to the campaign budget in the same transaction (R-29).
     * Concurrent decisions on the same commission are rejected via @Version (OptimisticLockingFailureException -> 409).
     */
    @Transactional
    public CommissionResponse decide(Long advertiserId, Long commissionId, CommissionDecisionRequest request) {
        Commission commission = commissionRepository.findById(commissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Commission not found"));

        if (!commission.getAdvertiserId().equals(advertiserId)) {
            log.warn("Commission {} decision rejected: advertiser {} is not owner", commissionId, advertiserId);
            throw new AccessDeniedException("You do not own this commission");
        }

        if (request.decision() == CommissionDecision.REFUSER
                && (request.motif() == null || request.motif().isBlank())) {
            throw new InvalidRequestException("motif is required when refusing a commission");
        }

        if (!commission.isPending()) {
            throw new BusinessRuleException("Commission has already been decided");
        }

        if (request.decision() == CommissionDecision.VALIDER) {
            commission.validate();
            log.info("Commission {} validated by advertiser {}", commissionId, advertiserId);
        } else {
            // Lock order (ADR-0001): ledger row first, then commission row
            budgetService.release(commission.getCampaignId(), commission.getAmount());
            commission.refuse(request.motif().trim());
            log.info("Commission {} refused by advertiser {} (released {} MAD)",
                    commissionId, advertiserId, commission.getAmount());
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
