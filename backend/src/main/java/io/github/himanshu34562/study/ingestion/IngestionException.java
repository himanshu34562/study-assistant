package io.github.himanshu34562.study.ingestion;

/** This document can't be processed. The message is written for the user who uploaded it. */
class IngestionException extends RuntimeException {

    IngestionException(String userMessage) {
        super(userMessage);
    }

    IngestionException(String userMessage, Throwable cause) {
        super(userMessage, cause);
    }
}
