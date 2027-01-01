package io.github.himanshu34562.study.ingestion;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.himanshu34562.study.common.ai.EmbeddingException;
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
        long start = System.nanoTime();
        try {
            int count = store(document);
            finish(document, null);
            log.info("Document {} is READY: {} chunks in {} ms", document.id(), count,
                    (System.nanoTime() - start) / 1_000_000);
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

    private int store(Claimed document) throws InterruptedException {
        List<Chunk> all = chunker.chunkPages(extractor.extract(document::open, document.contentType()));
        if (all.isEmpty()) {
            throw new IngestionException("No text found in this file. Scanned pages (images) are not supported.");
        }
        // After a failure or restart, chunks that were already embedded are skipped: AI quota is
        // scarce. The text is compared too, in case the chunking rules changed in between.
        Map<Integer, String> stored = chunks.findStored(document.id(), embedder.modelName());
        List<Chunk> missing = all.stream().filter(c -> !c.text().equals(stored.get(c.index()))).toList();
        for (int from = 0; from < missing.size(); from += batchSize) {
            List<Chunk> batch = missing.subList(from, Math.min(from + batchSize, missing.size()));
            List<float[]> vectors = embedder.embed(batch.stream().map(Chunk::text).toList());
            chunks.saveAll(document.id(), embedder.modelName(), batch, vectors);
        }
        chunks.deleteFrom(document.id(), all.size());
        return all.size();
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
            case EmbeddingException ai -> "The AI service is not available right now. Try again later.";
            default -> "Something went wrong while processing this file.";
        };
    }
}
