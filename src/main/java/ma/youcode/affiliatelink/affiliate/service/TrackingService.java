package ma.youcode.affiliatelink.affiliate.service;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrackingService {

    private static final Duration DEDUP_WINDOW = Duration.ofMinutes(10);

    private final ParticipationRepository participationRepository;
    private final ClickRepository clickRepository;
    private final OfferApi offerApi;
    private final IpHashService ipHashService;
    private final Clock clock;

    @Transactional
    public URI trackAndResolveRedirect(String code, String clientIp) {
        Participation participation = participationRepository.findByCode(code)
                .filter(Participation::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Affiliate link not found: " + code));

        CampaignDto campaign = offerApi.getCampaignById(participation.getCampaignId());
        if (campaign.status() != CampaignStatus.ACTIVE) {
            throw new ResourceNotFoundException("Campaign is not active for link: " + code);
        }

        Instant now = clock.instant();
        String ipHash = ipHashService.hash(clientIp);
        boolean recentBillable = clickRepository
                .existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                        participation.getId(), ipHash, now.minus(DEDUP_WINDOW)
                );

        UUID clickId = UUID.randomUUID();
        clickRepository.save(new Click(
                clickId, participation.getId(), campaign.id(), ipHash, !recentBillable, now
        ));

        return UriComponentsBuilder.fromUriString(campaign.landingUrl())
                .queryParam("aff_click_id", clickId)
                .build()
                .toUri();
    }
}
