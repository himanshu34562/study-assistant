package io.github.himanshu34562.study.notification;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import io.github.himanshu34562.study.ingestion.DocumentProcessed;

/**
 * Two steps, on purpose at different moments. Saving happens inside the transaction that marks the
 * document READY or FAILED, so a crash can't leave one without the other. Pushing happens after
 * the commit, so nobody is told about something that was rolled back.
 */
@Component
class NotificationListener {

    private final NotificationRepository notifications;
    private final NotificationBroadcast broadcast;
    private final ApplicationEventPublisher events;

    /** Internal to this module: carries the saved row from the first step to the second. */
    record Saved(Notification notification) {}

    NotificationListener(NotificationRepository notifications, NotificationBroadcast broadcast,
            ApplicationEventPublisher events) {
        this.notifications = notifications;
        this.broadcast = broadcast;
        this.events = events;
    }

    @EventListener  // runs at once, in the publisher's thread and transaction
    void save(DocumentProcessed event) {
        String type = event.ready() ? "DOCUMENT_READY" : "DOCUMENT_FAILED";
        String message = event.ready()
                ? event.filename() + " is ready."
                : event.filename() + " could not be processed. " + event.failureReason();
        events.publishEvent(new Saved(notifications.save(event.ownerId(), type, event.documentId(), message)));
    }

    @TransactionalEventListener  // after the commit
    void push(Saved saved) {
        broadcast.send(saved.notification());
    }
}
