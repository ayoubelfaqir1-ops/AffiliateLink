package ma.youcode.affiliatelink.offer.dto;

import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.PayoutModel;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CampaignResponse(
    Long id,
    String name,
    LocalDate startDate,
    LocalDate endDate,
    BigDecimal budget,
    PayoutModel payoutModel,
    BigDecimal payoutValue,
    CampaignStatus status
) {}
