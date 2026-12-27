package io.github.himanshu34562.study.auth;

import java.util.UUID;

/** JSON answer of a successful signup. No passwordHash field, so it can never leak. */
record SignupResponse(UUID id, String email) {}