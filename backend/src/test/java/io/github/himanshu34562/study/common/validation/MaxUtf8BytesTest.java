package io.github.himanshu34562.study.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

/** The constraint on its own: plain Hibernate Validator, no Spring. */
class MaxUtf8BytesTest {

    // A tiny 4-byte limit makes the boundaries easy to see.
    record Sample(@MaxUtf8Bytes(4) String text) {}

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll  // once for the class: building a factory is expensive
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll  // the factory holds resources; close it
    static void closeValidator() {
        factory.close();
    }

    @Test
    void countsBytesNotCharacters() {
        assertThat(validator.validate(new Sample("éé"))).isEmpty();     // 2 chars, 4 bytes: OK
        assertThat(validator.validate(new Sample("ééa"))).hasSize(1);   // 3 chars, 5 bytes: too long
    }

    @Test
    void asciiUpToTheLimitIsValid() {
        assertThat(validator.validate(new Sample("abcd"))).isEmpty();
    }

    @Test
    void nullIsLeftToNotNull() {
        assertThat(validator.validate(new Sample(null))).isEmpty();
    }

    @Test
    void violationNamesTheFieldAndTheLimit() {
        Set<ConstraintViolation<Sample>> violations = validator.validate(new Sample("abcde"));

        assertThat(violations).singleElement().satisfies(v -> {
            assertThat(v.getPropertyPath()).hasToString("text");  // the field, not a method name
            assertThat(v.getMessage()).isEqualTo("must be at most 4 bytes in UTF-8");  // {value} filled in
        });
    }
}
