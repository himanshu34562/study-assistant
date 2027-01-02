package io.github.himanshu34562.study.ingestion;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import io.github.himanshu34562.study.documents.DocumentProcessing;
import io.github.himanshu34562.study.documents.DocumentUploaded;
import jakarta.annotation.PreDestroy;

/**
 * Sends a message for every document that is waiting and has none yet.
 *
 * <p>A database commit and a message can't be made one atomic step: whichever comes first, a crash
 * in between loses or invents the other. So the upload only writes its row, and the row says
 * whether its message was sent (queued_at). An upload wakes this class; the timer catches
 * everything that was missed, for example while RabbitMQ was down. A crash after sending but
 * before the note in the row sends a message twice, which is why workers must cope with that.
 */
@Component
class IngestionRelay {

    private static final Logger log = LoggerFactory.getLogger(IngestionRelay.class);
    private static final int BATCH = 100;
    private static final long CONFIRM_SECONDS = 5;

    private final DocumentProcessing documents;
    private final RabbitTemplate rabbit;
    private final IngestionProperties properties;
    // One thread and room for one more run: while a run is in progress, any number of uploads need
    // just one further run to be seen, so the rest are dropped (DiscardPolicy). Its own thread,
    // so that no upload waits for RabbitMQ.
    private final ThreadPoolExecutor thread = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), Thread.ofPlatform().name("ingest-relay").factory(),
            new ThreadPoolExecutor.DiscardPolicy());

    IngestionRelay(DocumentProcessing documents, RabbitTemplate rabbit, IngestionProperties properties) {
        this.documents = documents;
        this.rabbit = rabbit;
        this.properties = properties;
    }

    @TransactionalEventListener  // after the commit: before it, the row isn't visible to others
    void on(DocumentUploaded event) {
        wake();
    }

    @Scheduled(fixedDelayString = "${app.ingestion.sweep-interval}")
    void wake() {
        thread.execute(this::run);
    }

    private void run() {
        try {
            int lost = documents.requeueLost(properties.lostAfter());
            if (lost > 0) {
                log.warn("{} documents were not finished within {} and are sent again", lost, properties.lostAfter());
            }
            while (sendBatch() == BATCH) {
                // a full batch: there may be more
            }
        } catch (AmqpException e) {
            log.warn("RabbitMQ is not available, documents wait in the database: {}", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.error("Could not send waiting documents to the queue", e);
        }
    }

    /** Sends first and waits for the confirmations after that: one round trip instead of 100. */
    private int sendBatch() throws InterruptedException {
        Map<UUID, CorrelationData> sent = new LinkedHashMap<>();
        for (UUID id : documents.unsent(BATCH)) {
            CorrelationData confirmation = new CorrelationData(id.toString());
            rabbit.convertAndSend("", IngestionMessaging.QUEUE, new IngestDocument(id), confirmation);
            sent.put(id, confirmation);
        }
        int confirmed = 0;
        for (Map.Entry<UUID, CorrelationData> entry : sent.entrySet()) {
            if (isConfirmed(entry.getValue())) {
                documents.markSent(entry.getKey());
                confirmed++;
            } else {
                log.warn("RabbitMQ did not accept the message for document {}, trying again later", entry.getKey());
            }
        }
        return confirmed;
    }

    // ack = RabbitMQ has it safely. getReturned() != null = it got there, but no such queue exists.
    private static boolean isConfirmed(CorrelationData message) throws InterruptedException {
        try {
            return message.getFuture().get(CONFIRM_SECONDS, TimeUnit.SECONDS).ack() && message.getReturned() == null;
        } catch (ExecutionException | TimeoutException e) {
            return false;
        }
    }

    @PreDestroy
    void stop() {
        thread.shutdownNow();
    }
}
