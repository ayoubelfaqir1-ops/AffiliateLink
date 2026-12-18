package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Affiliate Module: IpHashService Unit Tests")
class IpHashServiceTest {

    private static AffiliateProperties props(String secret) {
        return new AffiliateProperties(
                "http://localhost:8081",
                secret,
                Duration.ofDays(30),
                Duration.ofMinutes(10),
                new AffiliateProperties.Postback(new AffiliateProperties.Postback.RateLimit(60))
        );
    }

    private final IpHashService ipHashService = new IpHashService(
            props("test-hmac-secret-at-least-32-characters")
    );

    @Test
    @DisplayName("R-09: produces a 64-char hex HMAC-SHA256 hash and never returns plaintext IP")
    void produces64CharHexHash() {
        String ip = "192.168.1.42";
        String hash = ipHashService.hash(ip);

        assertThat(hash)
                .hasSize(64)
                .matches("[0-9a-f]{64}")
                .doesNotContain(ip);
    }

    @Test
    @DisplayName("R-09: deterministic for identical IP and secret")
    void deterministicForSameInput() {
        assertThat(ipHashService.hash("10.0.0.1"))
                .isEqualTo(ipHashService.hash("10.0.0.1"));
    }

    @Test
    @DisplayName("R-09: produces different hashes for different IPs or secrets")
    void differsForDifferentIpOrSecret() {
        IpHashService otherSecretService = new IpHashService(
                props("another-secret-key-at-least-32-chars")
        );

        assertThat(ipHashService.hash("10.0.0.1"))
                .isNotEqualTo(ipHashService.hash("10.0.0.2"))
                .isNotEqualTo(otherSecretService.hash("10.0.0.1"));
    }

    @Test
    @DisplayName("R-09: known HMAC-SHA256 test vector")
    void knownVector() {
        IpHashService service = new IpHashService(props("key"));

        assertThat(service.hash("The quick brown fox jumps over the lazy dog"))
                .isEqualTo("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
    }

    @Test
    @DisplayName("Missing or blank secret fails fast at startup")
    void missingSecretFailsFast() {
        assertThatThrownBy(() -> new IpHashService(props(" ")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new IpHashService(props(null)))
                .isInstanceOf(IllegalStateException.class);
    }
}
