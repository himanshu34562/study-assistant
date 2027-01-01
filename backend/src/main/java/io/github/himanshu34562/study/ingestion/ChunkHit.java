package io.github.himanshu34562.study.ingestion;

import java.util.UUID;

/** A search result: the chunk, where it came from, and its cosine similarity (1 = same direction). */
public record ChunkHit(UUID documentId, int index, int page, String content, double score) {}
