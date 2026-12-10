package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Affiliate Module: IpHasher Unit Tests (R-09)")
class IpHasherTest {

    private static IpHasher hasher(String secret) {
        return new IpHasher(new AffiliateProperties("http://localhost:8081", secret));
    }

    @Test
    @DisplayName("R-09: 64 hex chars, deterministic, never contains the clear IP")
    void hashIsHexAndStable() {
        IpHasher hasher = hasher("secret-one");

        String hash = hasher.hash("203.0.113.10");

        assertThat(hash).hasSize(64).matches("[0-9a-f]{64}").doesNotContain("203.0.113.10");
        assertThat(hasher.hash("203.0.113.10")).isEqualTo(hash);
    }

    @Test
    @DisplayName("R-09: known HMAC-SHA256 vector")
    void knownVector() {
        // HMAC-SHA256(key="key", msg="The quick brown fox jumps over the lazy dog")
        assertThat(hasher("key").hash("The quick brown fox jumps over the lazy dog"))
                .isEqualTo("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
    }

    @Test
    @DisplayName("R-09: different IP or different secret gives a different hash")
    void differentInputsDiffer() {
        assertThat(hasher("s").hash("203.0.113.10")).isNotEqualTo(hasher("s").hash("203.0.113.11"));
        assertThat(hasher("s1").hash("203.0.113.10")).isNotEqualTo(hasher("s2").hash("203.0.113.10"));
    }

    @Test
    @DisplayName("Missing secret fails fast at startup")
    void missingSecret() {
        assertThatThrownBy(() -> hasher(" ")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> hasher(null)).isInstanceOf(IllegalStateException.class);
    }
}
