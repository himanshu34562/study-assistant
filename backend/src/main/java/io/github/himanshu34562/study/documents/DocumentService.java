package io.github.himanshu34562.study.documents;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentInUseException;
import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentNotFailedException;
import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentNotFoundException;
import io.github.himanshu34562.study.documents.DocumentExceptions.DocumentTooLargeException;
import io.github.himanshu34562.study.documents.DocumentExceptions.EmptyDocumentException;
import io.github.himanshu34562.study.documents.DocumentExceptions.UnsupportedDocumentTypeException;

/** Upload, fetch and list documents. Every method takes the owner's id from the token. */
@Service
class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    /** Longest filename we keep (display only). */
    static final int MAX_FILENAME_LENGTH = 255;

    private final DocumentRepository documents;
    private final DocumentStorage storage;
    private final ApplicationEventPublisher events;
    private final long maxFileBytes;

    DocumentService(DocumentRepository documents, DocumentStorage storage,
            ApplicationEventPublisher events, StorageProperties properties) {
        this.documents = documents;
        this.storage = storage;
        this.events = events;
        this.maxFileBytes = properties.maxFileSize().toBytes();
    }

    /**
     * Stores the file and its row, in an order that leaves nothing behind on failure:
     *   1. copy to a temp file (hash + size + first bytes in one pass)
     *   2. detect the type from the bytes; reject early
     *   3. insert the row and publish DocumentUploaded (same transaction)
     *   4. move the file into place, last: if anything before fails, the transaction rolls back
     *      and the temp file is deleted in finally.
     * Remaining gap: if the commit itself fails after step 4, the file stays without a row (an
     * orphan a cleanup job could remove); it can't leave a row without its file.
     */
    @Transactional
    Document upload(UUID ownerId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new EmptyDocumentException();
        }
        if (file.getSize() > maxFileBytes) {  // Tomcat already enforces this; this is a second line
            throw new DocumentTooLargeException(maxFileBytes);
        }
        String filename = cleanFilename(file.getOriginalFilename());

        DocumentStorage.StagedFile staged = stage(file);
        try {
            DocumentType type = DocumentType.detect(staged.head(), filename)
                    .orElseThrow(UnsupportedDocumentTypeException::new);
            UUID id = documents.nextId();
            String storageKey = ownerId + "/" + id;  // built from ids only: no user text in paths
            Document document = documents.insert(id, ownerId, filename, type.mimeType(),
                    staged.sizeBytes(), staged.sha256(), storageKey);
            events.publishEvent(new DocumentUploaded(document.id(), ownerId));
            storage.commit(staged, storageKey);
            return document;
        } finally {
            storage.discard(staged);  // no-op after a successful commit (the temp file was moved)
        }
    }

    /** The owner's document, or 404 whether it doesn't exist or isn't theirs. */
    @Transactional(readOnly = true)
    Document get(UUID ownerId, UUID documentId) {
        return documents.findByIdAndOwner(documentId, ownerId).orElseThrow(DocumentNotFoundException::new);
    }

    @Transactional(readOnly = true)
    List<Document> list(UUID ownerId, UUID before, int limit) {
        return documents.listByOwner(ownerId, before, limit);
    }

    /** Puts a FAILED document back in line. Chunks embedded before the failure are not redone. */
    @Transactional
    Document retry(UUID ownerId, UUID documentId) {
        get(ownerId, documentId);  // 404 first, so a stranger learns nothing
        if (!documents.requeueFailed(documentId, ownerId)) {
            throw new DocumentNotFailedException();
        }
        events.publishEvent(new DocumentUploaded(documentId, ownerId));
        return get(ownerId, documentId);
    }

    /**
     * Row first, file second, and no transaction around both: if the file can't be removed, the user
     * still sees the document gone, and the leftover file is only wasted space. The other way round,
     * a failure could leave a document whose file is missing.
     */
    void delete(UUID ownerId, UUID documentId) {
        get(ownerId, documentId);  // 404 first, so a stranger learns nothing
        String storageKey = documents.deleteUnlessProcessing(documentId, ownerId)
                .orElseThrow(DocumentInUseException::new);
        try {
            storage.delete(storageKey);
        } catch (UncheckedIOException e) {
            log.warn("Document {} is deleted, but its file is still on disk", documentId, e);
        }
    }

    private DocumentStorage.StagedFile stage(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return storage.stage(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }

    /**
     * Display name only. Some browsers send a full client path ("C:\\Users\\me\\notes.pdf"), so
     * keep the part after the last slash or backslash, drop control characters, and cap length.
     */
    static String cleanFilename(String original) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("\\p{Cntrl}", "").strip();
        if (name.isEmpty()) {
            name = "document";
        }
        return name.length() > MAX_FILENAME_LENGTH ? name.substring(name.length() - MAX_FILENAME_LENGTH) : name;
    }
}
