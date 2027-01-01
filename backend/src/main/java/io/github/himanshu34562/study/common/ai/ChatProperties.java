package io.github.himanshu34562.study.common.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import io.github.himanshu34562.study.common.limit.RateLimit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** The app.chat block. fallbackModel answers when model can't; empty = no fallback. */
@Validated
@ConfigurationProperties("app.chat")
record ChatProperties(@NotNull AiProvider provider, @NotBlank String model, String fallbackModel,
        @NotNull Duration timeout, @Min(1) int maxOutputTokens, @NotNull @Valid RateLimit limit,
        @NotNull @Valid RetrySettings retry) {}
