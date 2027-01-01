package io.github.himanshu34562.study.common;

import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.limit.TooManyRequestsException;

/**
 * App-wide handler for Spring MVC's own errors (404, 405, 400...), all as RFC 9457 problem+json.
 * Replaces Spring Boot's default one (Boot backs off when a ResponseEntityExceptionHandler bean
 * exists). Additions: validation errors list every bad field, a failed AI call is a
 * 503, and asking too often is a 429 with Retry-After.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** One failed rule. Public so Jackson can read it; component names are the JSON keys. */
    public record FieldProblem(String field, String message) {}

    // Any endpoint that needs the AI right now (chat, search). What went wrong is for the log only.
    @ExceptionHandler(AiException.class)
    ProblemDetail aiUnavailable(AiException e) {
        log.warn("AI call failed: {}", e.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The AI service is busy or its free quota is used up. Try again later.");
        problem.setTitle("AI not available");
        return problem;
    }

    @ExceptionHandler(TooManyRequestsException.class)
    ResponseEntity<ProblemDetail> tooManyRequests(TooManyRequestsException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                "Too many questions in a short time. Try again in " + e.retryAfterSeconds() + " s.");
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds())).body(problem);
    }

    // Signature must match the parent exactly; @Override makes the compiler check it.
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldProblem(error.getField(), error.getDefaultMessage()))
                // Validation order isn't guaranteed: sort so clients and tests see a stable list.
                .sorted(Comparator.comparing(FieldProblem::field).thenComparing(FieldProblem::message))
                .toList();

        ProblemDetail body = ex.getBody();  // already status 400, title "Bad Request"
        body.setDetail("Some fields are invalid.");
        body.setProperty("errors", errors);  // extra RFC 9457 member, appears at the top level
        return handleExceptionInternal(ex, body, headers, status, request);
    }
}
