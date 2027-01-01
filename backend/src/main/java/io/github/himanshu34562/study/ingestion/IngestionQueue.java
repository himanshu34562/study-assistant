package io.github.himanshu34562.study.ingestion;

import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import io.github.himanshu34562.study.documents.DocumentProcessing;
import io.github.himanshu34562.study.documents.DocumentUploaded;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * Runs Ingestor on a small pool of worker threads, so an upload answers at once.
 *
 * <p>The list of waiting work is the documents table (status UPLOADED). The event and the
 * in-memory queue only make it start quickly: if they lose something (a crash, a full queue), the
 * sweep finds it in the table. Phase 5 replaces this with a real message queue.
 */
@Component
class IngestionQueue {

    private static final Logger log = LoggerFactory.getLogger(IngestionQueue.class);

    private final DocumentProcessing documents;
    private final Ingestor ingestor;
    private final int capacity;
    private final ThreadPoolExecutor workers;

    IngestionQueue(DocumentProcessing documents, Ingestor ingestor, IngestionProperties properties) {
        this.documents = documents;
        this.ingestor = ingestor;
        this.capacity = properties.queueCapacity();
        // Fixed size, and a bounded queue: a flood of uploads can't fill the memory.
        this.workers = new ThreadPoolExecutor(properties.workers(), properties.workers(), 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(capacity), Thread.ofPlatform().name("ingest-", 1).factory());
    }

    // Before the web server accepts requests, so nothing new can be PROCESSING yet.
    @PostConstruct
    void recover() {
        int count = documents.requeueInterrupted();
        if (count > 0) {
            log.info("{} documents were interrupted by the last shutdown and are waiting again", count);
        }
    }

    // After the upload's transaction commits: earlier, the worker could look for a row that isn't
    // visible to it yet.
    @TransactionalEventListener
    void on(DocumentUploaded event) {
        submit(event.documentId());
    }

    // Only when idle, so a document that is already queued isn't queued again and again. (Even
    // then it would be harmless: only one worker can claim it.)
    @Scheduled(fixedDelayString = "${app.ingestion.sweep-interval}")
    void sweep() {
        if (workers.getActiveCount() == 0 && workers.getQueue().isEmpty()) {
            documents.waiting(capacity).forEach(this::submit);
        }
    }

    private void submit(UUID documentId) {
        try {
            workers.execute(() -> ingestor.process(documentId));
        } catch (RejectedExecutionException e) {
            log.warn("Ingestion queue is full: document {} waits for the next sweep", documentId);
        }
    }

    @PreDestroy
    void stop() throws InterruptedException {
        workers.shutdownNow();  // interrupts the worker; its document is requeued at the next start
        workers.awaitTermination(5, TimeUnit.SECONDS);
    }
}
