package io.github.himanshu34562.study.common.ai;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Repeats a call that failed for a temporary reason, waiting longer each time (exponential
 * backoff): initialDelay, then 2x, 4x... up to maxDelay. A random part (jitter) keeps several
 * callers that failed together from all coming back at the same moment.
 *
 * <p>Written by hand instead of with Spring's RetryTemplate because the service can say how long
 * to wait, and that answer should win over our own guess.
 */
final class Retrier {

    private static final Logger log = LoggerFactory.getLogger(Retrier.class);

    /** Thread.sleep in the app; tests record the delays instead of waiting. */
    interface Sleeper {
        void sleep(Duration delay) throws InterruptedException;
    }

    /** Our own rate limit: how long to wait until this many requests may go out, zero = now. */
    interface Limit {
        Duration take(int requests);
    }

    private final RetrySettings settings;
    private final Sleeper sleeper;
    private final Limit limit;

    Retrier(RetrySettings settings, Sleeper sleeper, Limit limit) {
        this.settings = settings;
        this.sleeper = sleeper;
        this.limit = limit;
    }

    Retrier(RetrySettings settings, Sleeper sleeper) {
        this(settings, sleeper, requests -> Duration.ZERO);
    }

    /** requests = how many the service will count for this one call. */
    <T> T call(int requests, Supplier<T> action) {
        for (int attempt = 1; ; attempt++) {
            try {
                // Over our own limit is handled like a "too many requests" from the service.
                Duration wait = limit.take(requests);
                if (wait.isPositive()) {
                    throw new AiException("Our own rate limit is reached", true, wait, null);
                }
                return action.get();
            } catch (AiException e) {
                if (!e.retryable() || attempt >= settings.maxAttempts()) {
                    throw e;
                }
                // Asked to wait longer than we are willing to (e.g. the daily quota is used up):
                // give up now instead of blocking this thread for hours.
                if (e.retryAfter() != null && e.retryAfter().compareTo(settings.maxDelay()) > 0) {
                    throw e;
                }
                Duration delay = delayAfter(attempt, e.retryAfter());
                log.warn("Attempt {} of {} failed ({}), next one in {} ms",
                        attempt, settings.maxAttempts(), e.getMessage(), delay.toMillis());
                try {
                    sleeper.sleep(delay);
                } catch (InterruptedException interrupted) {  // the app is shutting down
                    Thread.currentThread().interrupt();       // keep the signal for the caller
                    throw e;
                }
            }
        }
    }

    private Duration delayAfter(int attempt, Duration asked) {
        long backoff = settings.initialDelay().toMillis() << Math.min(attempt - 1, 20);  // x2 each time
        long capped = Math.min(backoff, settings.maxDelay().toMillis());
        long jittered = capped / 2 + ThreadLocalRandom.current().nextLong(capped / 2 + 1);  // 50-100%
        // Never earlier than the service asked.
        return Duration.ofMillis(asked == null ? jittered : Math.max(jittered, asked.toMillis()));
    }
}
