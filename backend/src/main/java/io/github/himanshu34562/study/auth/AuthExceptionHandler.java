package io.github.himanshu34562.study.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns auth's own exceptions into problem+json, so controllers need no try/catch. */
@RestControllerAdvice
class AuthExceptionHandler {

    // 409 Conflict: the request is valid but clashes with existing data. The detail does not
    // repeat the email (the client knows it; keeps personal data out of logs and caches).
    @ExceptionHandler(EmailTakenException.class)
    ProblemDetail emailTaken(EmailTakenException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "An account with this email already exists.");
        problem.setTitle("Email already registered");
        return problem;  // Spring adds "instance" (the path) and the problem+json content type
    }

    // 401 for any failed login, one wording for unknown email and wrong password (no account
    // enumeration here, unlike signup). A 401 must carry WWW-Authenticate (RFC 9110).
    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ProblemDetail> invalidCredentials(InvalidCredentialsException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, "Invalid email or password.");
        problem.setTitle("Login failed");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem);
    }
}

