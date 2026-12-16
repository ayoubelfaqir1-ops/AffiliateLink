package ma.youcode.affiliatelink.affiliate.service;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.common.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * US7 - In-memory per-advertiser token bucket rate limiter for POST /api/v1/postbacks (F-07, R-34..R-36, ADR-0004).
 */
@Slf4j
@Component
public class PostbackRateLimiter {

    private final int perMinute;
    private final TimeMeter timeMeter;
    private final ConcurrentHashMap<Long, Bucket> buckets = new ConcurrentHashMap<>();

    @Autowired
    public PostbackRateLimiter(AffiliateProperties properties) {
        this(properties.postbackRateLimitPerMinute(), TimeMeter.SYSTEM_NANOTIME);
    }

    PostbackRateLimiter(int perMinute, TimeMeter timeMeter) {
        this.perMinute = perMinute;
        this.timeMeter = timeMeter;
    }

    public void consumeOrThrow(Long advertiserId) {
        Bucket bucket = buckets.computeIfAbsent(advertiserId, id -> createBucket());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            long nanos = probe.getNanosToWaitForRefill();
            long retryAfterSeconds = Math.max(1L, (nanos + 999_999_999L) / 1_000_000_000L);
            log.warn("Postback rate limit exceeded for advertiser {} (retryAfter={}s)", advertiserId, retryAfterSeconds);
            throw new RateLimitExceededException(retryAfterSeconds);
        }
    }

    private Bucket createBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(perMinute)
                .refillIntervally(perMinute, Duration.ofMinutes(1))
                .build();
        return Bucket.builder()
                .withCustomTimePrecision(timeMeter)
                .addLimit(limit)
                .build();
    }
}
