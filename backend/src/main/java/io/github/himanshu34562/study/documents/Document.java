package io.github.himanshu34562.study.documents;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the documents table (V2, V3). status goes UPLOADED -> PROCESSING -> READY or FAILED;
 * failureReason is null unless FAILED, and is written for the user. attempt counts how often a worker took it (V10).
 */
record Document(UUID id, UUID ownerId, String filename, String contentType, long sizeBytes,
        String sha256, String storageKey, String status, String failureReason, int attempt, Instant createdAt) {}
