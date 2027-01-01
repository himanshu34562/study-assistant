package io.github.himanshu34562.study.common;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The app.jwt block of application.yml, typed and checked at startup (@Validated): a missing or
 * short secret stops the app with a clear message instead of failing at the first login.
 */
@Validated
@ConfigurationProperties("app.jwt")
public record JwtProperties(
        // HS256 needs a 256-bit key: 32+ characters gives 32+ bytes.
        @NotBlank @Size(min = 32, message = "must be at least 32 characters") String secret,
        @NotBlank String issuer,
        @NotNull Duration ttl) {

    // The generated toString() would print the secret; never let a log line leak the key.
    @Override
    public String toString() {
        return "JwtProperties[secret=***, issuer=" + issuer + ", ttl=" + ttl + "]";
    }
}
