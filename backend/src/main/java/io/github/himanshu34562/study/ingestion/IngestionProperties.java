package io.github.himanshu34562.study.ingestion;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The app.ingestion block: chunk sizes, limits for untrusted files, and the worker pool. */
@Validated
@ConfigurationProperties("app.ingestion")
record IngestionProperties(
        @Min(1) int chunkSize,
        @Min(0) int chunkOverlap,
        @Min(1) int maxTextChars,
        @NotNull Duration extractTimeout,
        @Min(1) @Max(100) int embedBatchSize,
        @Min(1) int workers,
        @Min(1) int queueCapacity,
        @NotNull Duration sweepInterval) {}
