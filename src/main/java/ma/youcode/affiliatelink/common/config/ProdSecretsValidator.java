package ma.youcode.affiliatelink.common.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Fails application startup under the {@code prod} profile if any required secret
 * or production URL environment variable is missing or blank.
 */
@Profile("prod")
@Configuration(proxyBeanMethods = false)
public class ProdSecretsValidator {

    private final String dbUrl;
    private final String dbUsername;
    private final String dbPassword;
    private final String jwtSecret;
    private final String publicBaseUrl;
    private final String ipHashSecret;

    public ProdSecretsValidator(
            @Value("${DB_URL}") String dbUrl,
            @Value("${DB_USERNAME}") String dbUsername,
            @Value("${DB_PASSWORD}") String dbPassword,
            @Value("${JWT_SECRET}") String jwtSecret,
            @Value("${AFFILIATE_PUBLIC_BASE_URL}") String publicBaseUrl,
            @Value("${AFFILIATE_IP_HASH_SECRET}") String ipHashSecret
    ) {
        this.dbUrl = dbUrl;
        this.dbUsername = dbUsername;
        this.dbPassword = dbPassword;
        this.jwtSecret = jwtSecret;
        this.publicBaseUrl = publicBaseUrl;
        this.ipHashSecret = ipHashSecret;
    }

    @PostConstruct
    void validateNonBlank() {
        requireNonBlank(dbUrl, "DB_URL");
        requireNonBlank(dbUsername, "DB_USERNAME");
        requireNonBlank(dbPassword, "DB_PASSWORD");
        requireNonBlank(jwtSecret, "JWT_SECRET");
        requireNonBlank(publicBaseUrl, "AFFILIATE_PUBLIC_BASE_URL");
        requireNonBlank(ipHashSecret, "AFFILIATE_IP_HASH_SECRET");
    }

    private static void requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required production environment variable '" + name + "' must not be blank");
        }
    }
}
