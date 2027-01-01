package io.github.himanshu34562.study.common.ai;

import java.time.Duration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** How patiently Retrier tries again. Ingestion can wait a minute; a person in a chat can't. */
record RetrySettings(@Min(1) int maxAttempts, @NotNull Duration initialDelay, @NotNull Duration maxDelay) {}
