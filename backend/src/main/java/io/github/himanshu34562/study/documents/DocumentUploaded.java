package io.github.himanshu34562.study.documents;

import java.util.UUID;

/**
 * Published after a document row is saved. Phase 2's ingestion module listens for it to extract,
 * chunk and embed the file, so documents never calls ingestion directly (loose coupling; later
 * the same event can travel over a queue). Public: it is this module's API for other modules.
 */
public record DocumentUploaded(UUID documentId, UUID ownerId) {}
