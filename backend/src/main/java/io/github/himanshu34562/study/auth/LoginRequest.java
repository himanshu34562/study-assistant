package io.github.himanshu34562.study.auth;

import io.github.himanshu34562.study.common.validation.MaxUtf8Bytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * JSON body of POST /auth/login. Lighter rules than signup on purpose: no @Email or minimum
 * length (a login form shouldn't lecture about the password policy). Only limits that protect
 * the server: BCrypt rejects more than 72 bytes with an exception, so stop it here as a 400.
 */
record LoginRequest(
        @NotBlank @Size(max = 254) String email,
        @NotBlank @MaxUtf8Bytes(72) String password) {}
