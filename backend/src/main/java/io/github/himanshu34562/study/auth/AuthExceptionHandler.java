package io.github.himanshu34562.study.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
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
}
