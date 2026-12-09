package ma.youcode.affiliatelink.affiliate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * affiliate.public-base-url: the public address used to build affiliate links, e.g. http://localhost:8081
 */
@ConfigurationProperties(prefix = "affiliate")
public record AffiliateProperties(String publicBaseUrl) {
}
