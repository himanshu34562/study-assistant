package io.github.himanshu34562.study.common;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * The app.jwt block of application.yml, typed and checked at startup: a missing or short secret
 * stops the app with a clear message instead of failing at the first login.
 *
 * <p>The secret is checked in the constructor, not with @Size/@NotBlank like the other fields: when
 * an annotation fails, Spring Boot's startup report prints the rejected value, which would put the
 * secret in the logs (docs/DIFFICULTIES.md, P1-07). Our messages never contain it.
 */
@Validated
@ConfigurationProperties("app.jwt")
public record JwtProperties(
        String secret,
        @NotBlank String issuer,
        @NotNull Duration ttl) {

    // HS256 needs a 256-bit key: 32+ characters gives 32+ bytes.
    static final int MIN_SECRET_LENGTH = 32;

    // Compact constructor: runs before the record's fields are set, also when Spring binds it.
    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("app.jwt.secret is not set: put JWT_SECRET in the environment");
        }
        if (secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalArgumentException("app.jwt.secret (JWT_SECRET) must be at least "
                    + MIN_SECRET_LENGTH + " characters");
        }
    }

    // The generated toString() would print the secret; never let a log line leak the key.
    @Override
    public String toString() {
        return "JwtProperties[secret=***, issuer=" + issuer + ", ttl=" + ttl + "]";
    }
}
