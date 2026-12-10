package ma.youcode.affiliatelink.affiliate.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClickService {

    static final Duration BILLABLE_WINDOW = Duration.ofMinutes(10);
    static final String CLICK_ID_PARAM = "aff_click_id";

    private final ParticipationRepository participationRepository;
    private final ClickRepository clickRepository;
    private final OfferApi offerApi;
    private final IpHasher ipHasher;
    private final Clock clock;

    /**
     * US2 - records a click and returns the URL to redirect to. Rules R-06..R-10 (docs/spec.md, F-02).
     * Unknown code, deactivated participation or non-ACTIVE campaign: 404 and nothing is stored (R-07).
     */
    @Transactional
    public URI registerClick(String code, String ip) {
        Participation participation = participationRepository.findByCode(code)
                .filter(Participation::isActive)
                .orElseThrow(() -> {
                    log.warn("Click rejected: unknown or deactivated link code {}", code);
                    return new ResourceNotFoundException("Affiliate link not found");
                });

        if (!offerApi.isCampaignActive(participation.getCampaignId())) {
            log.warn("Click rejected: campaign {} is not ACTIVE (code {})", participation.getCampaignId(), code);
            throw new ResourceNotFoundException("Affiliate link not found");
        }

        CampaignDto campaign = offerApi.getCampaignById(participation.getCampaignId());

        Instant now = clock.instant();
        String ipHash = ipHasher.hash(ip);
        boolean billable = !clickRepository.existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                participation.getId(), ipHash, now.minus(BILLABLE_WINDOW));

        UUID clickId = UUID.randomUUID();
        clickRepository.save(new Click(clickId, participation.getId(), participation.getCampaignId(), ipHash, billable, now));
        log.info("Click {} on participation {} (campaign {}), billable={}", clickId, participation.getId(), participation.getCampaignId(), billable);

        // fromUri keeps an already-encoded landing URL (and its existing query string) untouched
        return UriComponentsBuilder.fromUri(URI.create(campaign.landingUrl()))
                .queryParam(CLICK_ID_PARAM, clickId)
                .build(true)
                .toUri();
    }
}
