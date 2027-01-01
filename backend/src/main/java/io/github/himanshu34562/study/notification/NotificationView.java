package io.github.himanshu34562.study.notification;

import java.time.Instant;
import java.util.UUID;

/** A notification as the client sees it, in the list and in the stream. */
record NotificationView(UUID id, String type, UUID documentId, String message, Instant createdAt) {

    static NotificationView of(Notification n) {
        return new NotificationView(n.id(), n.type(), n.documentId(), n.message(), n.createdAt());
    }
}
