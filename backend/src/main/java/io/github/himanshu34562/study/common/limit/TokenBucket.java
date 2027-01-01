package io.github.himanshu34562.study.common.limit;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * The token bucket: each key has a bucket that holds up to "burst" tokens and refills steadily.
 * A call takes one or more; too few left means wait. In Redis, so that several copies of the app share
 * one limit. The arithmetic runs inside Redis as a Lua script, because reading and writing in two
 * steps would let two callers take the same token.
 */
@Component
public class TokenBucket {

    private static final Logger log = LoggerFactory.getLogger(TokenBucket.class);
    private static final RedisScript<Long> TAKE = RedisScript.of(new ClassPathResource("redis/token-bucket.lua"), Long.class);

    private final StringRedisTemplate redis;

    public TokenBucket(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Zero = go ahead (the tokens were taken); otherwise how long until there are enough. */
    public Duration take(String key, RateLimit limit, int tokens) {
        try {
            Long wait = redis.execute(TAKE, List.of("bucket:" + key),
                    String.valueOf(limit.perMinute()), String.valueOf(limit.burst()), String.valueOf(tokens));
            return Duration.ofMillis(wait);
        } catch (DataAccessException e) {
            // Without Redis we don't limit: a missing helper must not stop the whole app, and
            // Gemini still has its own limits.
            log.warn("Redis is not available, so calls are not limited: {}", e.getMessage());
            return Duration.ZERO;
        }
    }
}
