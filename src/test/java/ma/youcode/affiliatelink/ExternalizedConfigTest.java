package ma.youcode.affiliatelink;

import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.common.config.ProdSecretsValidator;
import ma.youcode.affiliatelink.security.JwtProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("US1: Externalized Configuration, Validation & Prod Profile Secrets")
class ExternalizedConfigTest {

    private final ApplicationContextRunner propertiesRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PropertiesTestConfig.class)
            .withPropertyValues(
                    "jwt.secret=test-only-jwt-secret-key-with-at-least-32-chars",
                    "jwt.access-expiration-ms=900000",
                    "jwt.refresh-expiration-ms=604800000",
                    "affiliate.public-base-url=https://links.example.com",
                    "affiliate.ip-hash-secret=test-only-ip-hash-secret-at-least-32-chars",
                    "affiliate.attribution-window=30d",
                    "affiliate.click-dedup-window=10m",
                    "affiliate.postback.rate-limit.per-minute=60"
            );

    private final ApplicationContextRunner prodProfileRunner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(
                    ValidationAutoConfiguration.class,
                    PropertyPlaceholderAutoConfiguration.class
            ))
            .withUserConfiguration(ProdPropertiesTestConfig.class, ProdSecretsValidator.class);

    @Test
    @DisplayName("Valid properties bind into AffiliateProperties and JwtProperties and mask secrets")
    void validPropertiesBindAndMaskSecrets() {
        propertiesRunner
                .withPropertyValues(
                        "affiliate.attribution-window=14d",
                        "affiliate.click-dedup-window=25m",
                        "affiliate.postback.rate-limit.per-minute=120"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AffiliateProperties affiliate = context.getBean(AffiliateProperties.class);
                    JwtProperties jwt = context.getBean(JwtProperties.class);

                    assertThat(affiliate.publicBaseUrl()).isEqualTo("https://links.example.com");
                    assertThat(affiliate.attributionWindow()).isEqualTo(Duration.ofDays(14));
                    assertThat(affiliate.clickDedupWindow()).isEqualTo(Duration.ofMinutes(25));
                    assertThat(affiliate.postback().rateLimit().perMinute()).isEqualTo(120);
                    assertThat(affiliate.toString()).doesNotContain("test-only-ip-hash-secret");
                    assertThat(jwt.toString()).doesNotContain("test-only-jwt-secret");
                });
    }

    @Test
    @DisplayName("Zero attribution-window fails startup validation")
    void zeroAttributionWindowFails() {
        propertiesRunner
                .withPropertyValues("affiliate.attribution-window=0s")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Negative click-dedup-window fails startup validation")
    void negativeClickDedupWindowFails() {
        propertiesRunner
                .withPropertyValues("affiliate.click-dedup-window=-1m")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Zero postback rate limit fails startup validation")
    void zeroPostbackRateLimitFails() {
        propertiesRunner
                .withPropertyValues("affiliate.postback.rate-limit.per-minute=0")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Blank ip-hash-secret fails startup validation")
    void blankIpHashSecretFails() {
        propertiesRunner
                .withPropertyValues("affiliate.ip-hash-secret=   ")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Short jwt.secret (< 32 chars) fails startup validation")
    void shortJwtSecretFails() {
        propertiesRunner
                .withPropertyValues("jwt.secret=too-short")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Prod profile refuses to start when DB_PASSWORD is missing")
    void prodFailsWhenDbPasswordMissing() {
        prodProfileRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "DB_URL=jdbc:postgresql://prod-db:5432/affiliatelink",
                        "DB_USERNAME=affiliatelink_app",
                        "JWT_SECRET=prod-jwt-secret-key-with-at-least-32-characters",
                        "AFFILIATE_PUBLIC_BASE_URL=https://go.affiliatelink.ma",
                        "AFFILIATE_IP_HASH_SECRET=prod-ip-hash-secret-at-least-32-characters"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Prod profile refuses to start when JWT_SECRET is missing")
    void prodFailsWhenJwtSecretMissing() {
        prodProfileRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "DB_URL=jdbc:postgresql://prod-db:5432/affiliatelink",
                        "DB_USERNAME=affiliatelink_app",
                        "DB_PASSWORD=strong-prod-password",
                        "AFFILIATE_PUBLIC_BASE_URL=https://go.affiliatelink.ma",
                        "AFFILIATE_IP_HASH_SECRET=prod-ip-hash-secret-at-least-32-characters"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Prod profile refuses to start when DB_PASSWORD is blank")
    void prodFailsWhenDbPasswordBlank() {
        prodProfileRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "DB_URL=jdbc:postgresql://prod-db:5432/affiliatelink",
                        "DB_USERNAME=affiliatelink_app",
                        "DB_PASSWORD=   ",
                        "JWT_SECRET=prod-jwt-secret-key-with-at-least-32-characters",
                        "AFFILIATE_PUBLIC_BASE_URL=https://go.affiliatelink.ma",
                        "AFFILIATE_IP_HASH_SECRET=prod-ip-hash-secret-at-least-32-characters"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("Prod profile starts when all required env vars are supplied and allows overriding rules")
    void prodStartsWithAllRequiredEnvVars() {
        prodProfileRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "DB_URL=jdbc:postgresql://prod-db:5432/affiliatelink",
                        "DB_USERNAME=affiliatelink_app",
                        "DB_PASSWORD=strong-prod-password",
                        "JWT_SECRET=prod-jwt-secret-key-with-at-least-32-characters",
                        "AFFILIATE_PUBLIC_BASE_URL=https://go.affiliatelink.ma",
                        "AFFILIATE_IP_HASH_SECRET=prod-ip-hash-secret-at-least-32-characters",
                        "affiliate.attribution-window=45d"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AffiliateProperties affiliate = context.getBean(AffiliateProperties.class);
                    DataSourceProperties ds = context.getBean(DataSourceProperties.class);

                    assertThat(ds.getUrl()).isEqualTo("jdbc:postgresql://prod-db:5432/affiliatelink");
                    assertThat(ds.getPassword()).isEqualTo("strong-prod-password");
                    assertThat(affiliate.publicBaseUrl()).isEqualTo("https://go.affiliatelink.ma");
                    assertThat(affiliate.attributionWindow()).isEqualTo(Duration.ofDays(45));
                });
    }

    @Configuration
    @EnableConfigurationProperties({AffiliateProperties.class, JwtProperties.class})
    static class PropertiesTestConfig {
    }

    @Configuration
    @EnableConfigurationProperties({AffiliateProperties.class, JwtProperties.class, DataSourceProperties.class})
    static class ProdPropertiesTestConfig {
    }
}
