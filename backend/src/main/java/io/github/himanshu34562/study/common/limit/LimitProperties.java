package io.github.himanshu34562.study.common.limit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** The app.limits block. */
@Validated
@ConfigurationProperties("app.limits")
record LimitProperties(@NotNull @Valid RateLimit user) {}
