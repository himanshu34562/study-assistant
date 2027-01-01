package io.github.himanshu34562.study.common.limit;

import java.time.Duration;
import java.util.UUID;

import org.springframework.stereotype.Component;

/** Keeps one user from using up the AI quota that everybody shares. */
@Component
public class UserLimit {

    private final TokenBucket buckets;
    private final RateLimit limit;

    UserLimit(TokenBucket buckets, LimitProperties properties) {
        this.buckets = buckets;
        this.limit = properties.user();
    }

    /** Call before work that costs an AI call. Throws TooManyRequestsException (429). */
    public void check(UUID userId) {
        Duration wait = buckets.take("user:" + userId, limit, 1);
        if (wait.isPositive()) {
            throw new TooManyRequestsException(wait);
        }
    }
}
