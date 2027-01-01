package io.github.himanshu34562.study.common.limit;

import java.time.Duration;

/** The user asked too often. ApiExceptionHandler turns it into 429 with Retry-After. */
public class TooManyRequestsException extends RuntimeException {

    private final Duration wait;

    TooManyRequestsException(Duration wait) {
        super("rate limit reached");
        this.wait = wait;
    }

    /** Whole seconds, rounded up. */
    public long retryAfterSeconds() {
        return wait.plusMillis(999).toSeconds();
    }
}
