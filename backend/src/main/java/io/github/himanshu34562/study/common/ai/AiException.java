package io.github.himanshu34562.study.common.ai;

import java.time.Duration;

/**
 * An AI service (embeddings or chat) didn't give us a usable answer. retryable = the same call may work later
 * (rate limit, server error, network); otherwise trying again is pointless (bad key, bad request).
 */
public class AiException extends RuntimeException {

    private final boolean retryable;
    private final Duration retryAfter;  // how long the service asked us to wait; null if it didn't say

    public AiException(String message, boolean retryable, Duration retryAfter, Throwable cause) {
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
