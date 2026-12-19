package ma.youcode.affiliatelink.affiliate.service;

import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.affiliate.dto.ConversionResponse;
import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.Conversion;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ConversionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.InvalidRequestException;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.CommissionModele;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.PostbackRaison;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.PostbackResultat;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * US3 - an advertiser declares a sale or signup (F-03, R-11..R-18, ADR-0003).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConversionService {

    private final ConversionRepository conversionRepository;
    private final ClickRepository clickRepository;
    private final ParticipationRepository participationRepository;
    private final CommissionRepository commissionRepository;
    private final BudgetService budgetService;
    private final OfferApi offerApi;
    private final AffiliateProperties properties;
    private final AffiliateMetrics metrics;
    private final ObservationRegistry observationRegistry;
    private final Clock clock;

    /**
     * Order of the checks (ADR-0003, D-09): duplicate -> 404 -> 403 -> 409 (age, type, campaign) -> 400 -> insert.
     * (R-11, role ADVERTISER, is enforced by SecurityConfig before this method runs.)
     */
    @Transactional
    public PostbackResult declare(Long advertiserId, PostbackRequest request) {
        Observation observation = Observation.createNotStarted("affiliate.postback.process", observationRegistry)
                .lowCardinalityKeyValue("postback.type", request.type().name())
                .highCardinalityKeyValue("order.id", request.orderId())
                .highCardinalityKeyValue("click.id", request.clickId().toString());
        return observation.observe(() -> processDeclare(advertiserId, request, observation));
    }

    private PostbackResult processDeclare(Long advertiserId, PostbackRequest request, Observation observation) {
        Timer.Sample timerSample = metrics.startPostbackTimer();
        PostbackResultat resultat = PostbackResultat.REFUSE;
        PostbackRaison raison = PostbackRaison.AUCUNE;
        try {
            log.atInfo()
                    .addKeyValue("event", "postback.received")
                    .addKeyValue("advertiserId", advertiserId)
                    .addKeyValue("clickId", request.clickId())
                    .addKeyValue("orderId", request.orderId())
                    .addKeyValue("type", request.type())
                    .log("Postback received");

            // R-12: a retry always gets the same answer, so this runs before every other check
            Optional<Conversion> existing = conversionRepository.findByAdvertiserIdAndOrderId(advertiserId, request.orderId());
            if (existing.isPresent()) {
                resultat = PostbackResultat.DOUBLON;
                return duplicate(existing.get(), request);
            }

            // R-13
            Click click = clickRepository.findByClickId(request.clickId()).orElse(null);
            if (click == null) {
                raison = PostbackRaison.CLIC_INCONNU;
                log.atWarn()
                        .addKeyValue("event", "postback.rejected")
                        .addKeyValue("reason", "click_not_found")
                        .addKeyValue("advertiserId", advertiserId)
                        .addKeyValue("clickId", request.clickId())
                        .addKeyValue("orderId", request.orderId())
                        .log("Postback rejected: click not found");
                throw new ResourceNotFoundException("Click not found");
            }

            // R-14: the click's owner comes from its campaign; the advertiser id always comes from the token
            CampaignDto campaign = offerApi.getCampaignById(click.getCampaignId());
            if (!campaign.advertiserId().equals(advertiserId)) {
                raison = PostbackRaison.AUTRE_MARQUE;
                log.atWarn()
                        .addKeyValue("event", "postback.rejected")
                        .addKeyValue("reason", "not_campaign_owner")
                        .addKeyValue("advertiserId", advertiserId)
                        .addKeyValue("campaignId", campaign.id())
                        .addKeyValue("clickId", request.clickId())
                        .addKeyValue("orderId", request.orderId())
                        .log("Postback rejected: advertiser does not own campaign");
                throw new AccessDeniedException("This click does not belong to one of your campaigns");
            }

            // R-15: exact attribution window boundary is still allowed
            Duration attributionWindow = properties.attributionWindow();
            Instant now = clock.instant();
            if (click.getCreatedAt().plus(attributionWindow).isBefore(now)) {
                raison = PostbackRaison.FENETRE_DEPASSEE;
                log.atWarn()
                        .addKeyValue("event", "postback.rejected")
                        .addKeyValue("reason", "attribution_window_expired")
                        .addKeyValue("advertiserId", advertiserId)
                        .addKeyValue("campaignId", campaign.id())
                        .addKeyValue("clickId", request.clickId())
                        .addKeyValue("orderId", request.orderId())
                        .addKeyValue("attributionWindow", attributionWindow)
                        .log("Postback rejected: click outside attribution window");
                throw new BusinessRuleException("The click is older than " + formatWindow(attributionWindow));
            }

            // R-16
            String typeMismatchMessage = findTypeMismatchMessage(campaign.payoutModel(), request.type());
            if (typeMismatchMessage != null) {
                raison = PostbackRaison.TYPE_INCOMPATIBLE;
                log.atWarn()
                        .addKeyValue("event", "postback.rejected")
                        .addKeyValue("reason", "payout_model_mismatch")
                        .addKeyValue("advertiserId", advertiserId)
                        .addKeyValue("campaignId", campaign.id())
                        .addKeyValue("clickId", request.clickId())
                        .addKeyValue("orderId", request.orderId())
                        .addKeyValue("payoutModel", campaign.payoutModel())
                        .addKeyValue("type", request.type())
                        .log("Postback rejected: conversion type incompatible with payout model");
                throw new BusinessRuleException(typeMismatchMessage);
            }

            // R-17
            if (campaign.status() != CampaignStatus.ACTIVE) {
                raison = PostbackRaison.CAMPAGNE_INACTIVE;
                log.atWarn()
                        .addKeyValue("event", "postback.rejected")
                        .addKeyValue("reason", "campaign_not_active")
                        .addKeyValue("advertiserId", advertiserId)
                        .addKeyValue("campaignId", campaign.id())
                        .addKeyValue("campaignStatus", campaign.status())
                        .addKeyValue("clickId", request.clickId())
                        .addKeyValue("orderId", request.orderId())
                        .log("Postback rejected: campaign is not ACTIVE");
                throw new BusinessRuleException("The campaign is not ACTIVE");
            }

            // R-18: amount is only used (and required) for CPA_PERCENT; ignored otherwise
            BigDecimal amount = null;
            if (campaign.payoutModel() == PayoutModel.CPA_PERCENT) {
                if (request.amount() == null || request.amount().signum() <= 0) {
                    raison = PostbackRaison.MONTANT_INVALIDE;
                    log.atWarn()
                            .addKeyValue("event", "postback.rejected")
                            .addKeyValue("reason", "invalid_amount")
                            .addKeyValue("advertiserId", advertiserId)
                            .addKeyValue("campaignId", campaign.id())
                            .addKeyValue("clickId", request.clickId())
                            .addKeyValue("orderId", request.orderId())
                            .log("Postback rejected: invalid amount for CPA_PERCENT campaign");
                    throw new InvalidRequestException("amount is required and must be greater than 0 for a CPA_PERCENT campaign");
                }
                amount = request.amount();
            }

            int inserted = conversionRepository.insertIfAbsent(
                    click.getId(), advertiserId, request.orderId(), request.type().name(), amount, now);
            Conversion conversion = conversionRepository.findByAdvertiserIdAndOrderId(advertiserId, request.orderId())
                    .orElseThrow(() -> new IllegalStateException("Conversion not found right after insert"));

            if (inserted == 0) {
                // a concurrent identical postback won the race between our first check and the insert
                resultat = PostbackResultat.DOUBLON;
                log.atInfo()
                        .addKeyValue("event", "postback.duplicate")
                        .addKeyValue("reason", "concurrent_duplicate")
                        .addKeyValue("conversionId", conversion.getId())
                        .addKeyValue("advertiserId", advertiserId)
                        .addKeyValue("clickId", request.clickId())
                        .addKeyValue("orderId", request.orderId())
                        .log("Duplicate postback lost insert race: returning existing conversion");
                return new PostbackResult(responseFor(conversion), false);
            }

            BigDecimal commissionAmount = budgetService.calculateCommissionAmount(campaign, amount);
            if (!budgetService.tryReserve(campaign, commissionAmount)) {
                raison = PostbackRaison.BUDGET_EPUISE;
                log.atWarn()
                        .addKeyValue("event", "postback.rejected")
                        .addKeyValue("reason", "insufficient_budget")
                        .addKeyValue("advertiserId", advertiserId)
                        .addKeyValue("campaignId", campaign.id())
                        .addKeyValue("clickId", request.clickId())
                        .addKeyValue("orderId", request.orderId())
                        .addKeyValue("requiredAmount", commissionAmount)
                        .log("Postback rejected: insufficient campaign budget");
                throw new BusinessRuleException("Insufficient campaign budget");
            }

            Participation participation = participationRepository.findById(click.getParticipationId())
                    .orElseThrow(() -> new IllegalStateException("Participation not found for click " + click.getId()));
            Commission savedCommission = commissionRepository.save(Commission.forConversion(
                    participation.getId(),
                    participation.getPublisherId(),
                    campaign.id(),
                    advertiserId,
                    conversion.getId(),
                    commissionAmount,
                    now));
            Long commissionId = savedCommission != null ? savedCommission.getId() : null;

            metrics.recordCommission(toCommissionModele(campaign.payoutModel()));
            resultat = PostbackResultat.ACCEPTE;

            log.atInfo()
                    .addKeyValue("event", "postback.accepted")
                    .addKeyValue("conversionId", conversion.getId())
                    .addKeyValue("commissionId", commissionId)
                    .addKeyValue("clickId", request.clickId())
                    .addKeyValue("orderId", request.orderId())
                    .addKeyValue("campaignId", campaign.id())
                    .addKeyValue("advertiserId", advertiserId)
                    .addKeyValue("publisherId", participation.getPublisherId())
                    .addKeyValue("type", request.type())
                    .addKeyValue("amount", commissionAmount)
                    .log("Postback accepted and conversion recorded");
            log.atInfo()
                    .addKeyValue("event", "commission.created")
                    .addKeyValue("commissionId", commissionId)
                    .addKeyValue("conversionId", conversion.getId())
                    .addKeyValue("clickId", request.clickId())
                    .addKeyValue("campaignId", campaign.id())
                    .addKeyValue("advertiserId", advertiserId)
                    .addKeyValue("publisherId", participation.getPublisherId())
                    .addKeyValue("amount", commissionAmount)
                    .addKeyValue("status", "EN_ATTENTE")
                    .log("Commission created for conversion");
            return new PostbackResult(responseFor(conversion), true);
        } finally {
            observation.lowCardinalityKeyValue("postback.resultat", resultat.name().toLowerCase(Locale.ROOT));
            observation.lowCardinalityKeyValue("postback.raison", raison.name());
            metrics.recordPostback(timerSample, resultat, raison);
        }
    }

    private PostbackResult duplicate(Conversion existing, PostbackRequest request) {
        ConversionResponse response = responseFor(existing);
        if (!response.clickId().equals(request.clickId()) || existing.getType() != request.type()) {
            log.atWarn()
                    .addKeyValue("event", "postback.duplicate")
                    .addKeyValue("reason", "idempotent_payload_mismatch")
                    .addKeyValue("conversionId", existing.getId())
                    .addKeyValue("advertiserId", existing.getAdvertiserId())
                    .addKeyValue("clickId", request.clickId())
                    .addKeyValue("originalClickId", response.clickId())
                    .addKeyValue("orderId", request.orderId())
                    .addKeyValue("type", request.type())
                    .addKeyValue("originalType", existing.getType())
                    .log("Duplicate postback with different clickId or type: returning original conversion");
        } else {
            log.atInfo()
                    .addKeyValue("event", "postback.duplicate")
                    .addKeyValue("reason", "idempotent_replay")
                    .addKeyValue("conversionId", existing.getId())
                    .addKeyValue("advertiserId", existing.getAdvertiserId())
                    .addKeyValue("clickId", response.clickId())
                    .addKeyValue("orderId", request.orderId())
                    .addKeyValue("type", existing.getType())
                    .log("Duplicate postback ignored: returning existing conversion");
        }
        return new PostbackResult(response, false);
    }

    private ConversionResponse responseFor(Conversion conversion) {
        UUID publicClickId = clickRepository.findById(conversion.getClickId())
                .map(Click::getClickId)
                .orElseThrow(() -> new IllegalStateException("Click of conversion " + conversion.getId() + " not found"));
        return ConversionResponse.from(conversion, publicClickId);
    }

    private static String formatWindow(Duration window) {
        long days = window.toDays();
        if (days > 0 && window.equals(Duration.ofDays(days))) {
            return days == 1 ? "1 day" : days + " days";
        }
        return window.toString();
    }

    private static String findTypeMismatchMessage(PayoutModel model, ConversionType type) {
        return switch (model) {
            case CPC -> "A CPC campaign does not accept postbacks";
            case CPL -> type != ConversionType.SIGNUP ? "A CPL campaign only accepts SIGNUP postbacks" : null;
            case CPA_FIXED, CPA_PERCENT -> type != ConversionType.SALE
                    ? "A " + model + " campaign only accepts SALE postbacks" : null;
        };
    }

    private static CommissionModele toCommissionModele(PayoutModel model) {
        return switch (model) {
            case CPC -> CommissionModele.CPC;
            case CPL -> CommissionModele.CPL;
            case CPA_FIXED, CPA_PERCENT -> CommissionModele.CPA;
        };
    }
}
