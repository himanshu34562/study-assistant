package io.github.himanshu34562.study.documents;

/** The ways an upload or lookup can fail, each mapped to a status by DocumentsExceptionHandler. */
final class DocumentExceptions {

    private DocumentExceptions() {}

    /** 400: no file part, or a part with zero bytes. */
    static class EmptyDocumentException extends RuntimeException {
        EmptyDocumentException() {
            super("The file is empty.");
        }
    }

    /** 413: bigger than app.storage.max-file-size. */
    static class DocumentTooLargeException extends RuntimeException {
        DocumentTooLargeException(long maxBytes) {
            super("The file is larger than " + (maxBytes / (1024 * 1024)) + " MB.");
        }
    }

    /** 415: not a PDF, PPT or PPTX (by content and extension). */
    static class UnsupportedDocumentTypeException extends RuntimeException {
        UnsupportedDocumentTypeException() {
            super("Only PDF, PPT and PPTX files are accepted.");
        }
    }

    /** 409: only a FAILED document can be tried again. */
    static class DocumentNotFailedException extends RuntimeException {
        DocumentNotFailedException() {
            super("Only a document that failed can be tried again.");
        }
    }

    /** 409: the worker is reading it right now. */
    static class DocumentInUseException extends RuntimeException {
        DocumentInUseException() {
            super("This document is being processed. Try again when it is done.");
        }
    }

    /** 404: no such document, or it belongs to someone else (deliberately the same answer). */
    static class DocumentNotFoundException extends RuntimeException {
        DocumentNotFoundException() {
            super("Document not found.");
        }
    }
}
