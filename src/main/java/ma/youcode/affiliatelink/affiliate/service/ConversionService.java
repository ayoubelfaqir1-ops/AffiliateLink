package ma.youcode.affiliatelink.affiliate.service;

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
    private final Clock clock;

    /**
     * Order of the checks (ADR-0003, D-09): duplicate -> 404 -> 403 -> 409 (age, type, campaign) -> 400 -> insert.
     * (R-11, role ADVERTISER, is enforced by SecurityConfig before this method runs.)
     */
    @Transactional
    public PostbackResult declare(Long advertiserId, PostbackRequest request) {
        log.info("Advertiser {} declares a {} postback for order {}", advertiserId, request.type(), request.orderId());

        // R-12: a retry always gets the same answer, so this runs before every other check
        Optional<Conversion> existing = conversionRepository.findByAdvertiserIdAndOrderId(advertiserId, request.orderId());
        if (existing.isPresent()) {
            return duplicate(existing.get(), request);
        }

        // R-13
        Click click = clickRepository.findByClickId(request.clickId())
                .orElseThrow(() -> {
                    log.warn("Postback rejected: unknown click {}", request.clickId());
                    return new ResourceNotFoundException("Click not found");
                });

        // R-14: the click's owner comes from its campaign; the advertiser id always comes from the token
        CampaignDto campaign = offerApi.getCampaignById(click.getCampaignId());
        if (!campaign.advertiserId().equals(advertiserId)) {
            log.warn("Postback rejected: advertiser {} does not own campaign {}", advertiserId, campaign.id());
            throw new AccessDeniedException("This click does not belong to one of your campaigns");
        }

        // R-15: exact attribution window boundary is still allowed
        Duration attributionWindow = properties.attributionWindow();
        Instant now = clock.instant();
        if (click.getCreatedAt().plus(attributionWindow).isBefore(now)) {
            log.warn("Postback rejected: click {} is older than {}", request.clickId(), attributionWindow);
            throw new BusinessRuleException("The click is older than " + formatWindow(attributionWindow));
        }

        // R-16
        requireTypeMatchesModel(campaign.payoutModel(), request.type());

        // R-17
        if (campaign.status() != CampaignStatus.ACTIVE) {
            log.warn("Postback rejected: campaign {} is {}", campaign.id(), campaign.status());
            throw new BusinessRuleException("The campaign is not ACTIVE");
        }

        // R-18: amount is only used (and required) for CPA_PERCENT; ignored otherwise
        BigDecimal amount = null;
        if (campaign.payoutModel() == PayoutModel.CPA_PERCENT) {
            if (request.amount() == null || request.amount().signum() <= 0) {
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
            log.info("Postback for order {} lost a race with an identical one: returning the existing conversion", request.orderId());
            return new PostbackResult(responseFor(conversion), false);
        }

        BigDecimal commissionAmount = budgetService.calculateCommissionAmount(campaign, amount);
        if (!budgetService.tryReserve(campaign, commissionAmount)) {
            log.warn("Postback rejected: insufficient budget for campaign {} (order {})", campaign.id(), request.orderId());
            throw new BusinessRuleException("Insufficient campaign budget");
        }

        Participation participation = participationRepository.findById(click.getParticipationId())
                .orElseThrow(() -> new IllegalStateException("Participation not found for click " + click.getId()));
        commissionRepository.save(Commission.forConversion(
                participation.getId(),
                participation.getPublisherId(),
                campaign.id(),
                advertiserId,
                conversion.getId(),
                commissionAmount,
                now));

        log.info("Conversion {} and commission {} MAD (EN_ATTENTE) created (order {}, campaign {})",
                conversion.getId(), commissionAmount, request.orderId(), campaign.id());
        return new PostbackResult(responseFor(conversion), true);
    }

    private PostbackResult duplicate(Conversion existing, PostbackRequest request) {
        ConversionResponse response = responseFor(existing);
        if (!response.clickId().equals(request.clickId()) || existing.getType() != request.type()) {
            log.warn("Order {} resent with a different clickId or type: returning the original conversion {} (ADR-0003)",
                    request.orderId(), existing.getId());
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

    private static void requireTypeMatchesModel(PayoutModel model, ConversionType type) {
        switch (model) {
            case CPC -> throw new BusinessRuleException("A CPC campaign does not accept postbacks");
            case CPL -> {
                if (type != ConversionType.SIGNUP) {
                    throw new BusinessRuleException("A CPL campaign only accepts SIGNUP postbacks");
                }
            }
            case CPA_FIXED, CPA_PERCENT -> {
                if (type != ConversionType.SALE) {
                    throw new BusinessRuleException("A " + model + " campaign only accepts SALE postbacks");
                }
            }
        }
    }
}
