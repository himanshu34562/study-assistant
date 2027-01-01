package io.github.himanshu34562.study.common.limit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import io.github.himanshu34562.study.TestcontainersConfiguration;

/** The Lua script on a real Redis, and what happens without one. */
@SpringBootTest
@AutoConfigureMockMvc  // same settings as the other integration tests, so they share one context
@Import(TestcontainersConfiguration.class)
class TokenBucketTest {

    @Autowired
    private TokenBucket buckets;

    private final String key = "test:" + UUID.randomUUID();

    @Test
    void allowsABurstThenAsksToWaitThenRefills() throws Exception {
        RateLimit limit = new RateLimit(120, 3);  // one token per 500 ms
        for (int i = 0; i < 3; i++) {
            assertThat(buckets.take(key, limit, 1)).isZero();
        }

        Duration wait = buckets.take(key, limit, 1);
        assertThat(wait).isBetween(Duration.ofMillis(1), Duration.ofMillis(500));
        assertThat(buckets.take(key + "other", limit, 1)).isZero();

        Thread.sleep(wait.plusMillis(20));
        assertThat(buckets.take(key, limit, 1)).isZero();
    }

    @Test
    void manyCallersAtOnceNeverGetMoreThanTheBurst() throws Exception {
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Duration> take = () -> buckets.take(key, new RateLimit(1, 10), 1);
            List<Future<Duration>> results = threads.invokeAll(java.util.Collections.nCopies(50, take));
            int allowed = 0;
            for (Future<Duration> result : results) {
                allowed += result.get().isZero() ? 1 : 0;
            }
            assertThat(allowed).isEqualTo(10);
        }
    }

    @Test
    void aBatchTakesSeveralTokensOrNone() {
        RateLimit limit = new RateLimit(60, 20);  // one token per second
        assertThat(buckets.take(key, limit, 15)).isZero();

        assertThat(buckets.take(key, limit, 15)).isBetween(Duration.ofSeconds(9), Duration.ofSeconds(10));
        assertThat(buckets.take(key, limit, 5)).isZero();  // the refused batch took nothing
        assertThat(buckets.take(key + "big", limit, 500)).isZero();  // counted as a full bucket
    }

    @Test
    void withoutRedisNothingIsLimited() {
        LettuceConnectionFactory nowhere = new LettuceConnectionFactory(new RedisStandaloneConfiguration("localhost", 1));
        nowhere.afterPropertiesSet();
        nowhere.start();
        try {
            assertThat(new TokenBucket(new StringRedisTemplate(nowhere)).take(key, new RateLimit(1, 1), 1)).isZero();
        } finally {
            nowhere.destroy();
        }
    }
}
