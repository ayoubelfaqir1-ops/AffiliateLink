package ma.youcode.affiliatelink.offer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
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
            throw new AccessDeniedException("You do not own this campaign");
        }

        CampaignStatus targetStatus = request.status();
        log.info("Transitioning campaign ID: {} from {} to {}", id, campaign.getStatus(), targetStatus);

        if (targetStatus == CampaignStatus.ACTIVE) {
            Long offerId = campaign.getOffre().getId();

            campaignRepository.findByOffreIdAndStatus(offerId, CampaignStatus.ACTIVE)
                    .filter(existing -> !existing.getId().equals(campaign.getId()))
                    .ifPresent(existingActive -> {
                        log.info("Auto-pausing previously active campaign ID: {} on offer ID: {}", existingActive.getId(), offerId);
                        existingActive.pause();
                        publishTransition(existingActive, CampaignStatus.ACTIVE);
                    });
        }

        CampaignStatus previousStatus = campaign.getStatus();
        campaign.transitionTo(targetStatus, LocalDate.now());
        publishTransition(campaign, previousStatus);
        
        log.info("Successfully updated campaign ID: {} to status: {}", id, targetStatus);
        return campaignMapper.toResponse(campaign);
    }

    @Transactional
    public void pauseActiveCampaignsForAdvertiser(Long advertiserId) {
        log.info("Pausing all active campaigns for suspended advertiser ID: {}", advertiserId);
        List<Campaign> campaigns = campaignRepository.findByOffreAdvertiserIdAndStatus(advertiserId,
                CampaignStatus.ACTIVE);
        campaigns.forEach(campaign -> {
            log.info("Pausing campaign ID: {} for suspended advertiser ID: {}", campaign.getId(), advertiserId);
            campaign.pause();
            publishTransition(campaign, CampaignStatus.ACTIVE);
        });
        log.info("Paused {} active campaign(s) for advertiser ID: {}", campaigns.size(), advertiserId);
    }

    @Transactional
    public void pauseOnBudgetExhausted(Long campaignId) {
        campaignRepository.findById(campaignId).ifPresent(campaign -> {
            if (campaign.getStatus() == CampaignStatus.ACTIVE) {
                log.info("Pausing campaign ID: {} due to exhausted budget", campaignId);
                campaign.pause();
                publishTransition(campaign, CampaignStatus.ACTIVE);
            }
        });
    }

    @Transactional
    public int endExpiredCampaigns(LocalDate today) {
        List<Campaign> expired = campaignRepository.findByStatusAndEndDateBefore(CampaignStatus.ACTIVE, today);
        expired.forEach(campaign -> {
            log.info("Ending expired campaign ID: {} (endDate={})", campaign.getId(), campaign.getEndDate());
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
