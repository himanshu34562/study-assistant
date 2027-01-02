package io.github.himanshu34562.study.common.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import io.github.himanshu34562.study.common.limit.RateLimit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * The app.embedding block: which provider and model to use, and how to retry: patiently for
 * documents, quickly (queryRetry) for a question, because someone is waiting for the answer.
 * fakeDelay: how long the fake provider waits per call, to imitate a real one in load tests.
 */
@Validated
@ConfigurationProperties("app.embedding")
record EmbeddingProperties(@NotNull AiProvider provider, @NotBlank String model, @NotNull Duration timeout, @NotNull Duration fakeDelay,
        @NotNull @Valid RetrySettings retry, @NotNull @Valid RateLimit limit,
        @NotNull @Valid RetrySettings queryRetry, @NotNull @Valid RateLimit queryLimit) {}
