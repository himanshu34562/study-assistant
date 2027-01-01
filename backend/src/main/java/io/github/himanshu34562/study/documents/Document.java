package io.github.himanshu34562.study.documents;

import java.time.Instant;
import java.util.UUID;

/** One row of the documents table (V2__create_documents.sql). */
record Document(UUID id, UUID ownerId, String filename, String contentType, long sizeBytes,
        String sha256, String storageKey, String status, Instant createdAt) {}
