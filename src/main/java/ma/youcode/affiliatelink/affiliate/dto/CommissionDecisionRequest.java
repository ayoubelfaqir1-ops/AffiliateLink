package ma.youcode.affiliatelink.affiliate.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for PATCH /api/v1/commissions/{id} (F-05, R-26, R-27).
 */
public record CommissionDecisionRequest(
        @NotNull(message = "decision is required")
        CommissionDecision decision,

        @Size(max = 255, message = "motif must be at most 255 characters")
        String motif
) {}
