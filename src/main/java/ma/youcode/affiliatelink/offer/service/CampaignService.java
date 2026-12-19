package ma.youcode.affiliatelink.offer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
import ma.youcode.affiliatelink.offer.api.CampagneMiseEnPause;
import ma.youcode.affiliatelink.offer.api.CampagneReactivee;
import ma.youcode.affiliatelink.offer.api.CampagneTerminee;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.dto.CampaignResponse;
import ma.youcode.affiliatelink.offer.dto.UpdateCampaignStatusRequest;
import ma.youcode.affiliatelink.offer.entity.Campaign;
import ma.youcode.affiliatelink.offer.mapper.CampaignMapper;
import ma.youcode.affiliatelink.offer.repository.CampaignRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CampaignService {

    private final CampaignRepository campaignRepository;
    private final CampaignMapper campaignMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final AffiliateMetrics metrics;

    public List<CampaignResponse> getCampaigns(CampaignStatus status) {
        log.debug("Fetching campaigns with status filter: {}", status);
        List<Campaign> campaigns = (status != null)
                ? campaignRepository.findByStatus(status)
                : campaignRepository.findAll();
        return campaigns.stream().map(campaignMapper::toResponse).toList();
    }

    @Transactional
    public CampaignResponse updateStatus(Long id, UpdateCampaignStatusRequest request, Long advertiserId) {
        Campaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Campaign not found with id: " + id));

        if (!campaign.getOffre().getAdvertiserId().equals(advertiserId)) {
            log.atWarn()
                    .addKeyValue("event", "campaign.status_rejected")
                    .addKeyValue("reason", "not_owner")
                    .addKeyValue("campaignId", id)
                    .addKeyValue("advertiserId", advertiserId)
                    .log("Campaign status update rejected: advertiser does not own campaign");
            throw new AccessDeniedException("You do not own this campaign");
        }

        CampaignStatus targetStatus = request.status();

        if (targetStatus == CampaignStatus.ACTIVE) {
            Long offerId = campaign.getOffre().getId();

            campaignRepository.findByOffreIdAndStatus(offerId, CampaignStatus.ACTIVE)
                    .filter(existing -> !existing.getId().equals(campaign.getId()))
                    .ifPresent(existingActive -> {
                        log.atInfo()
                                .addKeyValue("event", "campaign.paused")
                                .addKeyValue("reason", "replaced_by_active_campaign")
                                .addKeyValue("campaignId", existingActive.getId())
                                .addKeyValue("offerId", offerId)
                                .addKeyValue("replacedByCampaignId", id)
                                .log("Auto-pausing previously active campaign on offer");
                        existingActive.pause();
                        publishTransition(existingActive, CampaignStatus.ACTIVE);
                    });
        }

        CampaignStatus previousStatus = campaign.getStatus();
        campaign.transitionTo(targetStatus, LocalDate.now());
        publishTransition(campaign, previousStatus);

        String eventName = targetStatus == CampaignStatus.PAUSED ? "campaign.paused" : "campaign.status_updated";
        log.atInfo()
                .addKeyValue("event", eventName)
                .addKeyValue("reason", "manual_transition")
                .addKeyValue("campaignId", id)
                .addKeyValue("advertiserId", advertiserId)
                .addKeyValue("previousStatus", previousStatus)
                .addKeyValue("newStatus", targetStatus)
                .log("Campaign status updated");
        return campaignMapper.toResponse(campaign);
    }

    @Transactional
    public void pauseActiveCampaignsForAdvertiser(Long advertiserId) {
        List<Campaign> campaigns = campaignRepository.findByOffreAdvertiserIdAndStatus(advertiserId,
                CampaignStatus.ACTIVE);
        campaigns.forEach(campaign -> {
            log.atInfo()
                    .addKeyValue("event", "campaign.paused")
                    .addKeyValue("reason", "advertiser_suspended")
                    .addKeyValue("campaignId", campaign.getId())
                    .addKeyValue("advertiserId", advertiserId)
                    .log("Campaign paused because advertiser was suspended");
            campaign.pause();
            publishTransition(campaign, CampaignStatus.ACTIVE);
            metrics.recordCampaignPause(AffiliateMetrics.CampaignPauseCause.ADVERTISER_SUSPENDU);
        });
    }

    @Transactional
    public void pauseOnBudgetExhausted(Long campaignId) {
        campaignRepository.findById(campaignId).ifPresent(campaign -> {
            if (campaign.getStatus() == CampaignStatus.ACTIVE) {
                log.atInfo()
                        .addKeyValue("event", "campaign.paused")
                        .addKeyValue("reason", "budget_exhausted")
                        .addKeyValue("campaignId", campaignId)
                        .log("Campaign paused because budget was exhausted");
                campaign.pause();
                publishTransition(campaign, CampaignStatus.ACTIVE);
                metrics.recordCampaignPause(AffiliateMetrics.CampaignPauseCause.BUDGET_EPUISE);
            }
        });
    }

    @Transactional
    public int endExpiredCampaigns(LocalDate today) {
        List<Campaign> expired = campaignRepository.findByStatusAndEndDateBefore(CampaignStatus.ACTIVE, today);
        expired.forEach(campaign -> {
            log.atInfo()
                    .addKeyValue("event", "campaign.ended")
                    .addKeyValue("reason", "expired")
                    .addKeyValue("campaignId", campaign.getId())
                    .addKeyValue("endDate", campaign.getEndDate())
                    .log("Expired campaign ended");
            campaign.transitionTo(CampaignStatus.ENDED, today);
            publishTransition(campaign, CampaignStatus.ACTIVE);
        });
        return expired.size();
    }

    private void publishTransition(Campaign campaign, CampaignStatus previousStatus) {
        CampaignStatus current = campaign.getStatus();
        if (current == previousStatus) {
            return;
        }
        switch (current) {
            case PAUSED -> eventPublisher.publishEvent(new CampagneMiseEnPause(campaign.getId()));
            case ENDED -> eventPublisher.publishEvent(new CampagneTerminee(campaign.getId()));
            case ACTIVE -> {
                if (previousStatus == CampaignStatus.PAUSED) {
                    eventPublisher.publishEvent(new CampagneReactivee(campaign.getId()));
                }
            }
            default -> { /* DRAFT has no participations */ }
        }
    }
}
