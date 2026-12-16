package ma.youcode.affiliatelink.affiliate.dto;

import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.PayoutModel;

import java.math.BigDecimal;

/**
 * US6 - One row in the advertiser dashboard (F-06, R-31).
 */
public record AdvertiserDashboardRow(
        Long campaignId,
        String campaignName,
        CampaignStatus status,
        PayoutModel payoutModel,
        BigDecimal payoutValue,
        long totalClicks,
        long billableClicks,
        long nonBillableClicks,
        long conversions,
        BigDecimal pendingEarnings,
        BigDecimal validatedEarnings,
        BigDecimal budget,
        BigDecimal committed,
        BigDecimal remaining
) {}
