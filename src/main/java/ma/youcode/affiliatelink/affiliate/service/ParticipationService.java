package ma.youcode.affiliatelink.affiliate.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.affiliate.dto.ParticipationResponse;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.profile.api.PublisherApi;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ParticipationService {

    private final ParticipationRepository participationRepository;
    private final OfferApi offerApi;
    private final PublisherApi publisherApi;
    private final LinkCodeGenerator linkCodeGenerator;
    private final AffiliateProperties properties;
    private final Clock clock;

    /**
     * US1 - a publisher joins a campaign. Rules R-01..R-05 (docs/spec.md, F-01).
     * R-01 (role PUBLISHER) is already enforced by SecurityConfig before this method runs.
     */
    @Transactional
    public ParticipationResponse join(Long campaignId, Long publisherId) {
        log.info("Publisher {} requests to join campaign {}", publisherId, campaignId);

        CampaignDto campaignDto = offerApi.getCampaignById(campaignId);

        if (!publisherApi.isStatusActive(publisherId)) {
            log.warn("Join rejected: publisher {} is not ACTIVE", publisherId);
            throw new BusinessRuleException("Publisher " + publisherId + " is not ACTIVE");
        }

        if (campaignDto.status() != CampaignStatus.ACTIVE) {
            log.warn("Join rejected: campaign {} is {} (not ACTIVE)", campaignId, campaignDto.status());
            throw new BusinessRuleException("Campaign " + campaignId + " is not ACTIVE");
        }

        if (participationRepository.existsByPublisherIdAndCampaignId(publisherId, campaignId)) {
            log.warn("Join rejected: publisher {} already participates in campaign {}", publisherId, campaignId);
            throw new BusinessRuleException("Publisher " + publisherId + " already participates in campaign " + campaignId);
        }

        String code = linkCodeGenerator.generate();
        int attempts = 1;
        while (participationRepository.existsByCode(code)) {
            if (attempts++ >= 5) {
                log.error("Could not generate a unique link code after 5 attempts (campaign {})", campaignId);
                throw new IllegalStateException("Could not generate a unique link code");
            }
            log.debug("Link code collision, generating a new one (attempt {})", attempts);
            code = linkCodeGenerator.generate();
        }

        Participation saved;
        try {
            // saveAndFlush: send the INSERT now, so a UNIQUE violation is thrown here, inside the try
            saved = participationRepository.saveAndFlush(
                    new Participation(publisherId, campaignId, campaignDto.advertiserId(), code, clock.instant()));
        } catch (DataIntegrityViolationException e) {
            // two identical requests passed the exists check at the same time; the DB constraint caught the second one
            log.warn("Join rejected (concurrent request): publisher {} already participates in campaign {}", publisherId, campaignId);
            throw new BusinessRuleException("Publisher " + publisherId + " already participates in campaign " + campaignId);
        }

        log.info("Publisher {} joined campaign {} (participation {})", publisherId, campaignId, saved.getId());
        return ParticipationResponse.from(saved, properties.publicBaseUrl());
    }
}
