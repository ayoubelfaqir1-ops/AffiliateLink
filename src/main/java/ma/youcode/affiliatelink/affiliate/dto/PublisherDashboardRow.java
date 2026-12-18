package ma.youcode.affiliatelink.affiliate.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * US6 - One row in the publisher dashboard (F-06, R-30).
 * REFUSEE commissions are excluded from earnings.
 */
public record PublisherDashboardRow(
        Long participationId,
        Long campaignId,
        String campaignName,
        String code,
        boolean active,
        Instant joinedAt,
        long totalClicks,
        long billableClicks,
        long nonBillableClicks,
        long conversions,
        BigDecimal pendingEarnings,
        BigDecimal validatedEarnings
) {}
