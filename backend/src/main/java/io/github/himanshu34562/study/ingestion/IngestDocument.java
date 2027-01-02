package io.github.himanshu34562.study.ingestion;

import java.util.UUID;

/**
 * The message on the queue: "process this document". Only the id, not the file or its state: the
 * message may arrive late or twice, and the worker should see how things are then, not how they were.
 */
record IngestDocument(UUID documentId) {}
