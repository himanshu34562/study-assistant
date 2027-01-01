package io.github.himanshu34562.study.documents;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;

/**
 * The app.storage block: where uploaded files live and how big one may be. Spring converts
 * "./data/uploads" to a Path and "25MB" to a DataSize. Tests point dir at target/test-uploads.
 */
@Validated
@ConfigurationProperties("app.storage")
record StorageProperties(@NotNull Path dir, @NotNull DataSize maxFileSize) {}
