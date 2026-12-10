package ma.youcode.affiliatelink.affiliate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * affiliate.public-base-url: the public address used to build affiliate links, e.g. http://localhost:8081
 * affiliate.ip-hash-secret: HMAC key used to hash visitor IPs (R-09). Comes from AFFILIATE_IP_HASH_SECRET, never logged.
 */
@ConfigurationProperties(prefix = "affiliate")
public record AffiliateProperties(String publicBaseUrl, String ipHashSecret) {

    @Override
    public String toString() {
        return "AffiliateProperties[publicBaseUrl=" + publicBaseUrl + ", ipHashSecret=***]";
    }
}
