package ma.youcode.affiliatelink.affiliate.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Externalized configuration for the affiliate module.
 *
 * <ul>
 *     <li>{@code affiliate.public-base-url}: public address used to build affiliate links</li>
 *     <li>{@code affiliate.ip-hash-secret}: HMAC key used to hash visitor IPs (R-09, never logged)</li>
 *     <li>{@code affiliate.attribution-window}: max click age accepted by postbacks (R-15, e.g. {@code 30d})</li>
 *     <li>{@code affiliate.click-dedup-window}: cooldown between two billable clicks per visitor/link (R-10, e.g. {@code 10m})</li>
 *     <li>{@code affiliate.postback.rate-limit.per-minute}: max postbacks per advertiser per minute (R-34)</li>
 * </ul>
 */
@Validated
@ConfigurationProperties(prefix = "affiliate")
public record AffiliateProperties(
        @NotBlank String publicBaseUrl,
        @NotBlank String ipHashSecret,
        @NotNull @DurationMin(inclusive = false) Duration attributionWindow,
        @NotNull @DurationMin Duration clickDedupWindow,
        @Valid @NotNull Postback postback
) {

    public record Postback(@Valid @NotNull RateLimit rateLimit) {
        public record RateLimit(@Min(1) int perMinute) {}
    }

    @Override
    public String toString() {
        return "AffiliateProperties[publicBaseUrl=" + publicBaseUrl
                + ", ipHashSecret=***"
                + ", attributionWindow=" + attributionWindow
                + ", clickDedupWindow=" + clickDedupWindow
                + ", postback=" + postback + "]";
    }
}
