package ma.youcode.affiliatelink.affiliate.dto;

import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Response body for commission decision (F-05) and commission listing (F-06).
 */
public record CommissionResponse(
        Long id,
        Long participationId,
        Long publisherId,
        Long campaignId,
        Long clickId,
        Long conversionId,
        BigDecimal amount,
        CommissionStatus status,
        String motif,
        Instant createdAt
) {
    public static CommissionResponse from(Commission commission) {
        return new CommissionResponse(
                commission.getId(),
                commission.getParticipationId(),
                commission.getPublisherId(),
                commission.getCampaignId(),
                commission.getClickId(),
                commission.getConversionId(),
                commission.getAmount(),
                commission.getStatus(),
                commission.getMotif(),
                commission.getCreatedAt()
        );
    }
}
