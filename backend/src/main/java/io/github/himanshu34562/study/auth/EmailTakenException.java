package io.github.himanshu34562.study.auth;

/** Signup with an email that already exists (any letter case). The controller maps it to 409. */
class EmailTakenException extends RuntimeException {

    // cause = the original DuplicateKeyException, kept for logs and debugging.
    EmailTakenException(String email, Throwable cause) {
        super("Email already registered: " + email, cause);
    }
}