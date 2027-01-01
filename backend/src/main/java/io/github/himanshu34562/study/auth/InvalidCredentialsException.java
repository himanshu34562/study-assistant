package io.github.himanshu34562.study.auth;

/**
 * Login failed. Deliberately one exception for "no such email" and "wrong password": the caller
 * must not learn which, or login would reveal who has an account.
 */
class InvalidCredentialsException extends RuntimeException {

    InvalidCredentialsException() {
        super("Invalid email or password");
    }
}
