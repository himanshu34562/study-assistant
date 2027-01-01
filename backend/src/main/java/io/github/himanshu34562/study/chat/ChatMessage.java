package io.github.himanshu34562.study.chat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A stored message. role is USER or ASSISTANT; only answers have citations. */
record ChatMessage(UUID id, String role, String content, List<Citation> citations, Instant createdAt) {}
