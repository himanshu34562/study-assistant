package io.github.himanshu34562.study.ingestion;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.EmbeddingProvider;
import io.github.himanshu34562.study.documents.DocumentProcessing;
import io.github.himanshu34562.study.documents.DocumentProcessing.Claimed;

/**
 * Turns one uploaded document into searchable chunks: extract, chunk, embed, store. Runs on a
 * worker thread (IngestionListener).
 *
 * <p>Not one big transaction on purpose: embedding can take minutes, and an open transaction would
 * hold one of our 5 database connections all that time. Each batch is stored on its own, and a
 * document only becomes searchable when it is READY, so half-finished work is never visible.
 */
@Service
class Ingestor {

    private static final Logger log = LoggerFactory.getLogger(Ingestor.class);

    private static final String GAVE_UP = "Processing did not finish after several tries.";

    private final DocumentProcessing documents;
    private final TextExtractor extractor;
    private final TextChunker chunker;
    private final EmbeddingProvider embedder;
    private final ChunkRepository chunks;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final int batchSize;

    Ingestor(DocumentProcessing documents, TextExtractor extractor, TextChunker chunker, EmbeddingProvider embedder,
            ChunkRepository chunks, ApplicationEventPublisher events, TransactionTemplate transaction,
            IngestionProperties properties) {
        this.documents = documents;
        this.extractor = extractor;
        this.chunker = chunker;
        this.embedder = embedder;
        this.chunks = chunks;
        this.events = events;
        this.transaction = transaction;
        this.batchSize = properties.embedBatchSize();
    }

    /**
     * Safe to call twice for the same document: a finished one is not touched, and of two workers
     * only the newer one can finish it. Returns normally when the document's fate is decided
     * (READY, FAILED, or nothing to do). Throws when this try should simply be repeated: the
     * database is unreachable or we are shutting down. That is not the document's fault.
     */
    void process(UUID documentId, boolean redelivered) {
        documents.claim(documentId, redelivered).ifPresentOrElse(this::process,
                () -> log.info("Document {} needs no processing: done, deleted, or already being processed",
                        documentId));
    }

    void giveUp(UUID documentId) {
        transaction.executeWithoutResult(status -> documents.giveUp(documentId, GAVE_UP)
                .ifPresent(document -> publishProcessed(document, GAVE_UP)));
    }

    private void process(Claimed document) {
        Stages stages = new Stages();
        try {
            int count = store(document, stages);
            finish(document, null);
            log.info("Document {} is READY: {} chunks in {} ms ({})", document.id(), count,
                    stages.totalMillis(), stages);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while processing document " + document.id(), e);
        } catch (RuntimeException e) {
            // Leave it PROCESSING: the message goes back to the queue and the next worker takes over.
            if (Thread.currentThread().isInterrupted()
                    || e instanceof DataAccessException || e instanceof TransactionException) {
                throw e;
            }
            log.warn("Document {} FAILED", document.id(), e);
            finish(document, reasonFor(e));
        }
    }

    private int store(Claimed document, Stages stages) throws InterruptedException {
        List<Chunk> all = chunker.chunkPages(extractor.extract(document::open, document.contentType()));
        stages.textDone();
        if (all.isEmpty()) {
            throw new IngestionException("No text found in this file. Scanned pages (images) are not supported.");
        }
        for (int from = 0; from < all.size(); from += batchSize) {
            List<Chunk> batch = all.subList(from, Math.min(from + batchSize, all.size()));
            List<float[]> vectors = vectorsFor(batch);
            stages.vectorsDone();
            chunks.saveAll(document.id(), embedder.modelName(), batch, vectors);
            stages.savingDone();
        }
        chunks.deleteFrom(document.id(), all.size());
        return all.size();
    }

    // AI quota is scarce, so a text that was embedded before is not sent again. That covers a retry
    // after a failure or restart, the same file uploaded twice, and repeated slides.
    private List<float[]> vectorsFor(List<Chunk> batch) {
        Map<String, String> textByHash = new LinkedHashMap<>();
        batch.forEach(c -> textByHash.put(Sha256.hex(c.text()), c.text()));
        Map<String, float[]> vectors = new HashMap<>(chunks.findVectors(embedder.modelName(), textByHash.keySet()));
        textByHash.keySet().removeAll(vectors.keySet());  // only the unknown ones are left
        if (!textByHash.isEmpty()) {
            List<float[]> fresh = embedder.embed(List.copyOf(textByHash.values()));
            int i = 0;
            for (String hash : textByHash.keySet()) {
                vectors.put(hash, fresh.get(i++));
            }
        }
        return batch.stream().map(c -> vectors.get(Sha256.hex(c.text()))).toList();
    }

    // Status and event in one transaction: listeners that wait for the commit never hear about a
    // status that was rolled back.
    private void finish(Claimed document, String failureReason) {
        transaction.executeWithoutResult(status -> {
            boolean stillOurs = failureReason == null
                    ? documents.markReady(document) : documents.markFailed(document, failureReason);
            if (stillOurs) {
                publishProcessed(document, failureReason);
            } else {
                log.warn("Document {} was taken over by another worker, attempt {} ends here",
                        document.id(), document.attempt());
            }
        });
    }

    private void publishProcessed(Claimed document, String failureReason) {
        events.publishEvent(new DocumentProcessed(
                document.id(), document.ownerId(), document.filename(), failureReason));
    }

    // Only messages we wrote for users get out; details stay in the log.
    private static String reasonFor(RuntimeException e) {
        return switch (e) {
            case IngestionException known -> known.getMessage();
            case AiException ai -> "The AI service is not available right now. Try again later.";
            default -> "Something went wrong while processing this file.";
        };
    }

    /** Where the time of one document went; the load test reads it from the log. */
    private static final class Stages {
        private final long start = System.nanoTime();
        private long last = start;
        private long text;
        private long vectors;
        private long saving;

        void textDone() { text += lap(); }
        void vectorsDone() { vectors += lap(); }
        void savingDone() { saving += lap(); }

        private long lap() {
            long now = System.nanoTime();
            long passed = now - last;
            last = now;
            return passed;
        }

        long totalMillis() { return (System.nanoTime() - start) / 1_000_000; }

        @Override
        public String toString() {
            return "text %d, vectors %d, saving %d".formatted(
                    text / 1_000_000, vectors / 1_000_000, saving / 1_000_000);
        }
    }
}
