package io.github.himanshu34562.study.common.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * The string's UTF-8 encoding must be at most value() bytes. @Size counts characters, but some
 * limits are in bytes: BCrypt reads only 72 bytes, and "é" is 2 bytes. null counts as valid
 * (that's @NotNull's job), like every built-in constraint.
 */
@Documented
@Constraint(validatedBy = MaxUtf8BytesValidator.class)  // the class with the actual check
@Target(ElementType.FIELD)          // fields only: on a record component it lands once, on the field
@Retention(RetentionPolicy.RUNTIME) // keep it in the .class file so the validator can see it
public @interface MaxUtf8Bytes {

    /** The byte limit. Named "value" so callers can write @MaxUtf8Bytes(72). */
    int value();

    // {value} is replaced with the limit, e.g. "must be at most 72 bytes in UTF-8".
    String message() default "must be at most {value} bytes in UTF-8";

    // Required by the Bean Validation spec on every constraint, even though we don't use them.
    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}