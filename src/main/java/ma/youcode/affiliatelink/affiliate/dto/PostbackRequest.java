package ma.youcode.affiliatelink.affiliate.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Body of POST /api/v1/postbacks: { clickId, orderId, type: SALE|SIGNUP, amount? }.
 * Shape errors are 400 here. R-18 (amount required for CPA_PERCENT) depends on the campaign,
 * so the service checks it.
 */
public record PostbackRequest(
        @NotNull(message = "clickId is required")
        UUID clickId,

        @NotBlank(message = "orderId is required")
        @Size(max = 120, message = "orderId must not exceed 120 characters")
        String orderId,

        @NotNull(message = "type is required (SALE or SIGNUP)")
        ConversionType type,

        @DecimalMin(value = "0.01", message = "amount must be strictly positive")
        @Digits(integer = 10, fraction = 2, message = "amount must have at most 2 decimals")
        BigDecimal amount
) {
}
