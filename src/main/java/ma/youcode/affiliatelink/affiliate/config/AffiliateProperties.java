package ma.youcode.affiliatelink.affiliate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * affiliate.public-base-url: the public address used to build affiliate links, e.g. http://localhost:8081
 * affiliate.ip-hash-secret: HMAC key used to hash visitor IPs (R-09). Comes from AFFILIATE_IP_HASH_SECRET, never logged.
 * affiliate.postback.rate-limit.per-minute: max postback requests per advertiser per minute (R-34, default 60).
 */
@ConfigurationProperties(prefix = "affiliate")
public record AffiliateProperties(String publicBaseUrl, String ipHashSecret, Postback postback) {

    @ConstructorBinding
    public AffiliateProperties {
        if (postback == null) {
            postback = new Postback(new RateLimit(60));
        }
    }

    public AffiliateProperties(String publicBaseUrl, String ipHashSecret) {
        this(publicBaseUrl, ipHashSecret, new Postback(new RateLimit(60)));
    }

    public int postbackRateLimitPerMinute() {
        return postback.rateLimit().perMinute();
    }

    @Override
    public String toString() {
        return "AffiliateProperties[publicBaseUrl=" + publicBaseUrl + ", ipHashSecret=***, postback=" + postback + "]";
    }

    public record Postback(RateLimit rateLimit) {
        public Postback {
            if (rateLimit == null) {
                rateLimit = new RateLimit(60);
            }
        }
    }

    public record RateLimit(int perMinute) {
        public RateLimit {
            if (perMinute <= 0) {
                perMinute = 60;
            }
        }
    }
}
