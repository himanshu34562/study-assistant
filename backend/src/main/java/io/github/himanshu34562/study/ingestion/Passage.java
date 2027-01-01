package io.github.himanshu34562.study.ingestion;

import java.util.UUID;

/** A search result: the text, where it comes from, and how close it is (1 = same direction). */
public record Passage(UUID documentId, String filename, int page, int chunkIndex, String text, double score) {}
