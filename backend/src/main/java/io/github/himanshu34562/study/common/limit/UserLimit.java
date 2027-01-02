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
        check(userId, 1);
    }

    /** cost = about how many questions this is worth. */
    public void check(UUID userId, int cost) {
        Duration wait = buckets.take("user:" + userId, limit, cost);
        if (wait.isPositive()) {
            throw new TooManyRequestsException(wait);
        }
    }
}
