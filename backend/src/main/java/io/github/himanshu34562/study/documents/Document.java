package io.github.himanshu34562.study.documents;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the documents table (V2, V3). status goes UPLOADED -> PROCESSING -> READY or FAILED;
 * failureReason is null unless FAILED, and is written for the user.
 */
record Document(UUID id, UUID ownerId, String filename, String contentType, long sizeBytes,
        String sha256, String storageKey, String status, String failureReason, Instant createdAt) {}
