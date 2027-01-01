package io.github.himanshu34562.study.auth;

import io.github.himanshu34562.study.common.validation.MaxUtf8Bytes;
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
        @NotBlank @Email @Size(max = 254) String email,  // 254: practical max length of an address
        @NotNull @Size(min = 8, message = "must be at least 8 characters")
        @MaxUtf8Bytes(SignupRequest.BCRYPT_MAX_BYTES) String password) {  // errors report "password"

    // BCrypt reads at most 72 bytes, and Spring Security rejects longer input with an exception.
    static final int BCRYPT_MAX_BYTES = 72;
}
