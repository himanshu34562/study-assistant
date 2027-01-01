package io.github.himanshu34562.study.common.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** The app.embedding block: which provider to use, how to reach Gemini, and how to retry. */
@Validated
@ConfigurationProperties("app.embedding")
record EmbeddingProperties(@NotNull Provider provider, @NotNull @Valid Gemini gemini, @NotNull @Valid Retry retry) {

    enum Provider { GEMINI, FAKE }

    // No annotation on apiKey: a failed one would print the key at startup (P1-07). AiConfig checks it.
    record Gemini(String apiKey, @NotBlank String baseUrl, @NotBlank String model, @NotNull Duration timeout) {

        @Override
        public String toString() {
            return "Gemini[apiKey=***, baseUrl=" + baseUrl + ", model=" + model + ", timeout=" + timeout + "]";
        }
    }

    record Retry(@Min(1) int maxAttempts, @NotNull Duration initialDelay, @NotNull Duration maxDelay) {}
}
