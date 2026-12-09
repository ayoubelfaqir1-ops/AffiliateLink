package ma.youcode.affiliatelink.offer.api;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CampaignDto(
    Long id,
    Long offerId,
    Long advertiserId,
    String landingUrl,
    String name,
    LocalDate startDate,
    LocalDate endDate,
    BigDecimal budget,
    PayoutModel payoutModel,
    BigDecimal payoutValue,
    CampaignStatus status
) {}
