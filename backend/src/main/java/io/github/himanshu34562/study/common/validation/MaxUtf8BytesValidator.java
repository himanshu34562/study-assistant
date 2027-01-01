package io.github.himanshu34562.study.common.validation;

import java.nio.charset.StandardCharsets;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** The logic behind @MaxUtf8Bytes. Hibernate Validator creates it; public so it can. */
public class MaxUtf8BytesValidator implements ConstraintValidator<MaxUtf8Bytes, String> {

    private int maxBytes;

    // Called once with the annotation found on the field: read its limit.
    @Override
    public void initialize(MaxUtf8Bytes annotation) {
        maxBytes = annotation.value();
    }

    // Called for each value. null is valid here; @NotNull reports missing values.
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || value.getBytes(StandardCharsets.UTF_8).length <= maxBytes;
    }
}
