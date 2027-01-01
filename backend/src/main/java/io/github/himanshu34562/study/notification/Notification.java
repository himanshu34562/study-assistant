package io.github.himanshu34562.study.notification;

import java.time.Instant;
import java.util.UUID;

/** One row of the notifications table. Clients get a NotificationView. */
record Notification(UUID id, UUID userId, String type, UUID documentId, String message, Instant createdAt) {}
