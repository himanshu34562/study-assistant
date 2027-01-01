package io.github.himanshu34562.study.documents;

import java.io.InputStream;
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

    /** A document taken for processing. open() reads the file; the caller closes the stream. */
    public record Claimed(UUID id, UUID ownerId, String filename, String contentType, Opener opener) {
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

    /** Takes a waiting document, or empty if it is gone, done, or someone else already has it. */
    public Optional<Claimed> claim(UUID documentId) {
        return documents.claim(documentId).map(d -> new Claimed(
                d.id(), d.ownerId(), d.filename(), d.contentType(), () -> storage.open(d.storageKey())));
    }

    public void markReady(UUID documentId) {
        documents.finish(documentId, "READY", null);
    }

    /** reason is shown to the user. */
    public void markFailed(UUID documentId, String reason) {
        documents.finish(documentId, "FAILED", reason);
    }

    /** Oldest first. */
    public List<UUID> waiting(int limit) {
        return documents.findWaiting(limit);
    }

    /**
     * Puts documents that were being processed when the app stopped back in line. Only correct at
     * startup, and only while one copy of the app runs: another copy's work would be reset too.
     */
    public int requeueInterrupted() {
        return documents.requeueProcessing();
    }

    /** id -> filename of the user's READY documents. */
    public Map<UUID, String> readyDocuments(UUID ownerId) {
        return documents.findReady(ownerId);
    }
}
