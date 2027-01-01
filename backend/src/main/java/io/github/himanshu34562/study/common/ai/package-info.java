/**
 * The AI layer: our own interfaces in front of every AI provider, their implementations and their
 * fakes. Published to other modules with {@code @NamedInterface}, like {@code common.validation}.
 */
@NamedInterface("ai")
package io.github.himanshu34562.study.common.ai;

import org.springframework.modulith.NamedInterface;
