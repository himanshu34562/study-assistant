package io.github.himanshu34562.study.agent;

import java.time.Instant;
import java.util.UUID;

/** Something the user wants to go over again. */
record RevisionItem(UUID id, String topic, String note, boolean done, Instant createdAt) {}
