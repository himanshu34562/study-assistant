package io.github.himanshu34562.study.common.limit;

import jakarta.validation.constraints.Min;

/** perMinute requests on average; burst = how many may come at once. At most perMinute + burst in any minute. */
public record RateLimit(@Min(1) int perMinute, @Min(1) int burst) {}
