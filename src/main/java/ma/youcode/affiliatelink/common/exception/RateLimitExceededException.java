package ma.youcode.affiliatelink.common.exception;

import lombok.Getter;

/**
 * Thrown when an advertiser exceeds their postback rate limit (F-07, R-35).
 */
@Getter
public class RateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(long retryAfterSeconds) {
        super("Postback rate limit exceeded. Retry after " + retryAfterSeconds + " seconds.");
        this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
    }
}
