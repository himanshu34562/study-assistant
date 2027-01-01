package io.github.himanshu34562.study.ingestion;

import java.util.UUID;

/**
 * Processing ended. failureReason is null when the document is READY. Carries the filename and
 * owner so that listeners need not ask the documents module.
 */
public record DocumentProcessed(UUID documentId, UUID ownerId, String filename, String failureReason) {

    public boolean ready() {
        return failureReason == null;
    }
}
