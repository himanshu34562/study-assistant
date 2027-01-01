package io.github.himanshu34562.study.common.ai;

import java.time.Duration;

/**
 * The embedding service didn't give us usable vectors. retryable = the same call may work later
 * (rate limit, server error, network); otherwise trying again is pointless (bad key, bad request).
 */
public class EmbeddingException extends RuntimeException {

    private final boolean retryable;
    private final Duration retryAfter;  // how long the service asked us to wait; null if it didn't say

    public EmbeddingException(String message, boolean retryable, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
        this.retryAfter = retryAfter;
    }

    public boolean retryable() {
        return retryable;
    }

    Duration retryAfter() {
        return retryAfter;
    }
}
