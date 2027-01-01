package io.github.himanshu34562.study.common.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The waiting rules, with a sleeper that records instead of sleeping. */
class RetrierTest {

    private final List<Duration> slept = new ArrayList<>();
    private final Retrier retrier = new Retrier(
            new RetrySettings(4, Duration.ofSeconds(2), Duration.ofSeconds(6)), slept::add);
    private int calls;

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @Test
    void waitsLongerEachTimeThenSucceeds() {
        assertThat(retrier.call(1, () -> failTimes(3, temporary(null)))).isEqualTo("ok");

        assertThat(calls).isEqualTo(4);
        // Backoff 2, 4, 8 s; the last is capped at 6. Jitter leaves 50-100% of each.
        assertThat(slept).hasSize(3);
        assertThat(slept.get(0)).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(2));
        assertThat(slept.get(1)).isBetween(Duration.ofSeconds(2), Duration.ofSeconds(4));
        assertThat(slept.get(2)).isBetween(Duration.ofSeconds(3), Duration.ofSeconds(6));
    }

    @Test
    void givesUpAfterTheLastAttempt() {
        assertThatThrownBy(() -> retrier.call(1, () -> failTimes(99, temporary(null))))
                .isInstanceOf(AiException.class);
        assertThat(calls).isEqualTo(4);
    }

    @Test
    void permanentErrorsAreNotRetried() {
        assertThatThrownBy(() -> retrier.call(1, () -> failTimes(99, new AiException("bad key", false, null, null))))
                .hasMessage("bad key");
        assertThat(calls).isEqualTo(1);
    }

    @Test
    void theServersOwnDelayWinsUnlessItIsTooLong() {
        retrier.call(1, () -> failTimes(1, temporary(Duration.ofSeconds(5))));
        assertThat(slept).containsExactly(Duration.ofSeconds(5));

        calls = 0;
        assertThatThrownBy(() -> retrier.call(1, () -> failTimes(1, temporary(Duration.ofHours(3)))))
                .isInstanceOf(AiException.class);
        assertThat(calls).isEqualTo(1);
    }

    @Test
    void ourOwnLimitDelaysTheCallBeforeItIsMade() {
        Deque<Duration> waits = new ArrayDeque<>(List.of(Duration.ofSeconds(4), Duration.ZERO));
        Retrier limited = new Retrier(new RetrySettings(4, Duration.ofSeconds(2), Duration.ofSeconds(6)), slept::add,
                requests -> waits.remove());

        assertThat(limited.call(1, () -> failTimes(0, null))).isEqualTo("ok");

        assertThat(calls).isEqualTo(1);
        assertThat(slept).containsExactly(Duration.ofSeconds(4));
    }

    @Test
    void interruptStopsTheWaitAndStaysVisible() {
        Retrier interrupted = new Retrier(new RetrySettings(4, Duration.ofSeconds(2), Duration.ofSeconds(6)),
                delay -> { throw new InterruptedException(); });

        assertThatThrownBy(() -> interrupted.call(1, () -> failTimes(99, temporary(null))))
                .isInstanceOf(AiException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    private String failTimes(int times, AiException failure) {
        if (++calls <= times) {
            throw failure;
        }
        return "ok";
    }

    private static AiException temporary(Duration retryAfter) {
        return new AiException("busy", true, retryAfter, null);
    }
}
