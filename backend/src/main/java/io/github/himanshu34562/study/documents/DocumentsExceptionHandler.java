package io.github.himanshu34562.study.documents;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentInUseException;
import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentNotFailedException;
import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentNotFoundException;
import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentTooLargeException;
import io.github.himanshu34562.study.documents.DocumentExceptions.EmptyDocumentException;
import io.github.himanshu34562.study.documents.DocumentExceptions.UnsupportedDocumentTypeException;

/** The documents module's errors as problem+json. Tomcat's own size limit is handled by
 *  ApiExceptionHandler's parent (MaxUploadSizeExceededException -> 413). */
@RestControllerAdvice
class DocumentsExceptionHandler {

    @ExceptionHandler(EmptyDocumentException.class)
    ProblemDetail empty(EmptyDocumentException e) {
        return problem(HttpStatus.BAD_REQUEST, "Empty file", e.getMessage());
    }

    @ExceptionHandler(DocumentTooLargeException.class)
    ProblemDetail tooLarge(DocumentTooLargeException e) {
        return problem(HttpStatus.CONTENT_TOO_LARGE, "File too large", e.getMessage());
    }

    @ExceptionHandler(UnsupportedDocumentTypeException.class)
    ProblemDetail unsupported(UnsupportedDocumentTypeException e) {
        return problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported file type", e.getMessage());
    }

    // 404, not 403, for someone else's document: 403 would confirm that the id exists.
    @ExceptionHandler(DocumentNotFoundException.class)
    ProblemDetail notFound(DocumentNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Document not found", e.getMessage());
    }

    @ExceptionHandler(DocumentNotFailedException.class)
    ProblemDetail notFailed(DocumentNotFailedException e) {
        return problem(HttpStatus.CONFLICT, "Nothing to try again", e.getMessage());
    }

    @ExceptionHandler(DocumentInUseException.class)
    ProblemDetail inUse(DocumentInUseException e) {
        return problem(HttpStatus.CONFLICT, "Document in use", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
