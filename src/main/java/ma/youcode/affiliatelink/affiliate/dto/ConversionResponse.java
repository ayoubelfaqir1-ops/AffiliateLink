package ma.youcode.affiliatelink.affiliate.dto;

import ma.youcode.affiliatelink.affiliate.entity.Conversion;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Answer of POST /api/v1/postbacks (201 new, 200 duplicate: same body). Exposes the public click UUID, never the internal id. */
public record ConversionResponse(
        Long id,
        UUID clickId,
        String orderId,
        ConversionType type,
        BigDecimal amount,
        Instant createdAt
) {
    public static ConversionResponse from(Conversion conversion, UUID clickId) {
        return new ConversionResponse(
                conversion.getId(),
                clickId,
                conversion.getOrderId(),
                conversion.getType(),
                conversion.getAmount(),
                conversion.getCreatedAt()
        );
    }
}
