package ma.youcode.affiliatelink.affiliate.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrackingService {

    private static final String CLICK_ID_PARAM = "aff_click_id";

    private final ParticipationRepository participationRepository;
    private final ClickRepository clickRepository;
    private final CommissionRepository commissionRepository;
    private final BudgetService budgetService;
    private final OfferApi offerApi;
    private final IpHashService ipHashService;
    private final AffiliateProperties properties;
    private final AffiliateMetrics metrics;
    private final Clock clock;

    /**
     * US2 - records a click and returns the URL to redirect to. Rules R-06..R-10 (docs/spec.md, F-02).
     * Unknown code, deactivated participation or non-ACTIVE campaign: 404 and nothing is stored (R-07).
     * Every rejection uses the same message and never logs the code or the IP.
     */
    @Transactional
    public URI trackAndResolveRedirect(String code, String clientIp) {
        Participation participation = participationRepository.findByCode(code)
                .filter(Participation::isActive)
                .orElseThrow(() -> {
                    log.atWarn()
                            .addKeyValue("event", "click.rejected")
                            .addKeyValue("reason", "unknown_or_inactive_link")
                            .log("Click rejected: unknown or deactivated link");
                    return new ResourceNotFoundException("Affiliate link not found");
                });

        CampaignDto campaign = offerApi.getCampaignById(participation.getCampaignId());
        if (campaign.status() != CampaignStatus.ACTIVE) {
            log.atWarn()
                    .addKeyValue("event", "click.rejected")
                    .addKeyValue("reason", "campaign_not_active")
                    .addKeyValue("campaignId", campaign.id())
                    .addKeyValue("campaignStatus", campaign.status())
                    .log("Click rejected: campaign is not ACTIVE");
            throw new ResourceNotFoundException("Affiliate link not found");
        }

        // Nothing flips a campaign to ENDED when its date passes yet, so the dates are checked here too.
        // Both bounds are inclusive and use the UTC day of the injected clock.
        // TODO (follow-up): scheduled job to end expired campaigns + ask offer to end the campaign when found here.
        LocalDate today = LocalDate.now(clock);
        if (today.isBefore(campaign.startDate()) || today.isAfter(campaign.endDate())) {
            log.atWarn()
                    .addKeyValue("event", "click.rejected")
                    .addKeyValue("reason", "outside_campaign_dates")
                    .addKeyValue("campaignId", campaign.id())
                    .addKeyValue("startDate", campaign.startDate())
                    .addKeyValue("endDate", campaign.endDate())
                    .log("Click rejected: campaign is ACTIVE but outside its dates");
            throw new ResourceNotFoundException("Affiliate link not found");
        }

        // only http(s) landing pages: never redirect a visitor to javascript:, file:, ...
        URI landing = URI.create(campaign.landingUrl());
        String scheme = landing.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            log.atError()
                    .addKeyValue("event", "click.rejected")
                    .addKeyValue("reason", "invalid_landing_url")
                    .addKeyValue("campaignId", campaign.id())
                    .log("Click rejected: campaign has a non-http(s) landing URL");
            throw new ResourceNotFoundException("Affiliate link not found");
        }

        // built before any write; fromUri + build(true) keeps an already-encoded landing URL untouched
        UUID clickId = UUID.randomUUID();
        URI target = UriComponentsBuilder.fromUri(landing)
                .queryParam(CLICK_ID_PARAM, clickId)
                .build(true)
                .toUri();

        Instant now = clock.instant();
        String ipHash = ipHashService.hash(clientIp);
        boolean recentBillable = clickRepository
                .existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                        participation.getId(), ipHash, now.minus(properties.clickDedupWindow()));

        boolean billable = !recentBillable;
        Click savedClick = clickRepository.save(new Click(
                clickId, participation.getId(), campaign.id(), ipHash, billable, now));
        metrics.recordClick(billable);
        log.atInfo()
                .addKeyValue("event", "click.recorded")
                .addKeyValue("clickId", clickId)
                .addKeyValue("participationId", participation.getId())
                .addKeyValue("campaignId", campaign.id())
                .addKeyValue("publisherId", participation.getPublisherId())
                .addKeyValue("billable", billable)
                .log("Click recorded");

        if (campaign.payoutModel() == PayoutModel.CPC && billable) {
            BigDecimal commissionAmount = budgetService.calculateCommissionAmount(campaign, null);
            if (budgetService.tryReserve(campaign, commissionAmount)) {
                Commission savedCommission = commissionRepository.save(Commission.forClick(
                        participation.getId(),
                        participation.getPublisherId(),
                        campaign.id(),
                        campaign.advertiserId(),
                        savedClick.getId(),
                        commissionAmount,
                        now));
                Long commissionId = savedCommission != null ? savedCommission.getId() : null;
                metrics.recordCommission(AffiliateMetrics.CommissionModele.CPC);
                log.atInfo()
                        .addKeyValue("event", "commission.created")
                        .addKeyValue("commissionId", commissionId)
                        .addKeyValue("clickId", clickId)
                        .addKeyValue("campaignId", campaign.id())
                        .addKeyValue("advertiserId", campaign.advertiserId())
                        .addKeyValue("publisherId", participation.getPublisherId())
                        .addKeyValue("amount", commissionAmount)
                        .addKeyValue("status", "EN_ATTENTE")
                        .log("Commission created for CPC click");
            } else {
                log.atWarn()
                        .addKeyValue("event", "commission.skipped")
                        .addKeyValue("reason", "insufficient_budget")
                        .addKeyValue("clickId", clickId)
                        .addKeyValue("campaignId", campaign.id())
                        .addKeyValue("amount", commissionAmount)
                        .log("CPC click recorded without commission: insufficient budget");
            }
        }

        return target;
    }
}
