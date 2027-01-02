package io.github.himanshu34562.study.ingestion;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.EmbeddingProvider;
import io.github.himanshu34562.study.documents.DocumentProcessing;
import io.github.himanshu34562.study.documents.DocumentProcessing.Claimed;

/**
 * Turns one uploaded document into searchable chunks: extract, chunk, embed, store. Runs on a
 * worker thread (IngestionQueue).
 *
 * <p>Not one big transaction on purpose: embedding can take minutes, and an open transaction would
 * hold one of our 5 database connections all that time. Each batch is stored on its own, and a
 * document only becomes searchable when it is READY, so half-finished work is never visible.
 */
@Service
class Ingestor {

    private static final Logger log = LoggerFactory.getLogger(Ingestor.class);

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

    /** Safe to call twice for the same document: only the first call gets to claim it. */
    void process(UUID documentId) {
        documents.claim(documentId).ifPresent(this::process);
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
            log.info("Shutting down: document {} will be processed again at the next start", document.id());
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                log.info("Shutting down: document {} will be processed again at the next start", document.id());
                return;  // not the document's fault: leave it PROCESSING, the next start requeues it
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
            if (failureReason == null) {
                documents.markReady(document.id());
            } else {
                documents.markFailed(document.id(), failureReason);
            }
            events.publishEvent(new DocumentProcessed(
                    document.id(), document.ownerId(), document.filename(), failureReason));
        });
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
