package io.github.himanshu34562.study.agent;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The app.agent block: where one request has to stop. */
@Validated
@ConfigurationProperties("app.agent")
record AgentProperties(@Min(2) int maxSteps, @Min(1) int maxToolCalls, @NotNull Duration maxTime) {}
