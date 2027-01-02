package io.github.himanshu34562.study.documents;

import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

/**
 * What other modules may do with documents: take one to process, report how it went, and ask which
 * ones are ready. Status rules stay here, in the module that owns the table. Not for controllers:
 * except for readyDocuments, these methods don't check who is asking.
 */
@Service
public class DocumentProcessing {

    /**
     * A document taken for processing. open() reads the file; the caller closes the stream.
     * attempt says which try this is: it must be given back unchanged to finish the document.
     */
    public record Claimed(UUID id, UUID ownerId, String filename, String contentType, int attempt, Opener opener) {
        public InputStream open() {
            return opener.open();
        }
    }

    /** Hides where the file is stored. */
    public interface Opener {
        InputStream open();
    }

    private final DocumentRepository documents;
    private final DocumentStorage storage;

    DocumentProcessing(DocumentRepository documents, DocumentStorage storage) {
        this.documents = documents;
        this.storage = storage;
    }

    /**
     * Takes a waiting document, or empty if it is gone, done, or someone else has it. With
     * takeOver, also one that is being processed: RabbitMQ delivers a message again only when the
     * worker that had it failed or disappeared. If that worker is alive after all, its attempt
     * number is now out of date, and it can't finish the document any more.
     */
    public Optional<Claimed> claim(UUID documentId, boolean takeOver) {
        return documents.claim(documentId, takeOver).map(this::claimed);
    }

    /** False if the document isn't this attempt's any more; then nothing was changed. */
    public boolean markReady(Claimed document) {
        return documents.finish(document.id(), document.attempt(), "READY", null);
    }

    /** reason is shown to the user. False as for markReady. */
    public boolean markFailed(Claimed document, String reason) {
        return documents.finish(document.id(), document.attempt(), "FAILED", reason);
    }

    /** Ends an unfinished document whoever has it. Empty if there is nothing left to end. */
    public Optional<Claimed> giveUp(UUID documentId, String reason) {
        return documents.giveUp(documentId, reason).map(this::claimed);
    }

    /** Waiting documents without a message on the queue, oldest first. */
    public List<UUID> unsent(int limit) {
        return documents.findUnsent(limit);
    }

    public void markSent(UUID documentId) {
        documents.markSent(documentId);
    }

    /** Puts documents back in line whose message or worker got lost without anyone noticing. */
    public int requeueLost(Duration after) {
        return documents.requeueLost(after);
    }

    private Claimed claimed(Document d) {
        return new Claimed(d.id(), d.ownerId(), d.filename(), d.contentType(), d.attempt(),
                () -> storage.open(d.storageKey()));
    }

    /** id -> filename of the user's READY documents. */
    public Map<UUID, String> readyDocuments(UUID ownerId) {
        return documents.findReady(ownerId);
    }
}
