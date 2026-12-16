package ma.youcode.affiliatelink.affiliate.service;

import io.github.bucket4j.TimeMeter;
import ma.youcode.affiliatelink.common.exception.RateLimitExceededException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Affiliate Module: PostbackRateLimiter Unit Tests (US7)")
class PostbackRateLimiterTest {

    private static final class FakeTimeMeter implements TimeMeter {
        private final AtomicLong nanos = new AtomicLong(1_000_000_000L);

        @Override
        public long currentTimeNanos() {
            return nanos.get();
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }

        void advanceSeconds(long seconds) {
            nanos.addAndGet(TimeUnit.SECONDS.toNanos(seconds));
        }
    }

    @Test
    @DisplayName("R-34 / R-35: allows N requests per minute, rejects (N+1)th with Retry-After, refills after 1 minute")
    void enforcesPerMinuteLimitAndRefillsAfterOneMinute() {
        FakeTimeMeter time = new FakeTimeMeter();
        PostbackRateLimiter limiter = new PostbackRateLimiter(5, time);

        for (int i = 0; i < 5; i++) {
            assertThatCode(() -> limiter.consumeOrThrow(20L)).doesNotThrowAnyException();
        }

        assertThatThrownBy(() -> limiter.consumeOrThrow(20L))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(ex -> {
                    RateLimitExceededException rle = (RateLimitExceededException) ex;
                    assertThat(rle.getRetryAfterSeconds()).isBetween(1L, 60L);
                });

        // After 1 minute, tokens refill without sleeping
        time.advanceSeconds(60);
        assertThatCode(() -> limiter.consumeOrThrow(20L)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("R-36 / S-32: limits are independent per advertiser")
    void limitsAreIndependentPerAdvertiser() {
        FakeTimeMeter time = new FakeTimeMeter();
        PostbackRateLimiter limiter = new PostbackRateLimiter(2, time);

        limiter.consumeOrThrow(20L);
        limiter.consumeOrThrow(20L);
        assertThatThrownBy(() -> limiter.consumeOrThrow(20L))
                .isInstanceOf(RateLimitExceededException.class);

        // Karim (advertiser 30L) is unaffected
        assertThatCode(() -> limiter.consumeOrThrow(30L)).doesNotThrowAnyException();
        assertThatCode(() -> limiter.consumeOrThrow(30L)).doesNotThrowAnyException();
    }
}
