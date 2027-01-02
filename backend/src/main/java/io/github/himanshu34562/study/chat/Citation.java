package io.github.himanshu34562.study.chat;

import java.util.UUID;

/** One source an answer used: [number] in the text. page is the page or slide. */
public record Citation(int number, UUID documentId, String filename, int page, String snippet) {}
