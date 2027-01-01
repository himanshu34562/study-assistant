package io.github.himanshu34562.study.common;

import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * App-wide handler for Spring MVC's own errors (404, 405, 400...), all as RFC 9457 problem+json.
 * Replaces Spring Boot's default one (Boot backs off when a ResponseEntityExceptionHandler bean
 * exists). The only change: validation errors list every bad field.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /** One failed rule. Public so Jackson can read it; component names are the JSON keys. */
    public record FieldProblem(String field, String message) {}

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
