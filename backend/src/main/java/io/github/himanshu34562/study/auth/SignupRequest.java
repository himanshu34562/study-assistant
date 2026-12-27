package io.github.himanshu34562.study.auth;

import java.nio.charset.StandardCharsets;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * JSON body of POST /auth/signup. Only these two fields are read; anything else a client sends
 * is ignored. @Valid in the controller checks every rule here before the service runs.
 * Component names are the JSON keys: renaming them changes the API.
 */
record SignupRequest(
    @NotBlank @Email @Size(max = 254) String email ,  // 254: practical max length of an address
    @NotNull @Size(min = 8, message = "must be at least 8 characters") String password) {

        // BCrypt reads at most 72 bytes, and Spring Security rejects longer input with an exception.
        static final int BCRYPT_MAX_BYTES = 72;

        // @Size counts characters; BCrypt counts UTF-8 bytes ("é" is 2 bytes). Bean Validation also
        // checks getter-style methods, so the name MUST start with "is" or the rule is silently
        // skipped. null returns true here and is reported by @NotNull instead.
        @AssertTrue(message = "must be at most 72 bytes in UTF-8") boolean isPasswordWithinBcryptLimit() {
            return password == null || password.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_BYTES;
        }
}