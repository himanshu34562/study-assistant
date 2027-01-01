/**
 * Reusable Bean Validation constraints (for now {@link MaxUtf8Bytes}).
 *
 * <p>Spring Modulith treats a module's subpackages as internal, so without this annotation
 * {@code auth}'s use of {@code @MaxUtf8Bytes} would fail {@code ModularityTest}.
 * {@code @NamedInterface} publishes this one package as part of {@code common}'s API.
 */
@NamedInterface("validation")
package io.github.himanshu34562.study.common.validation;

import org.springframework.modulith.NamedInterface;
