package io.github.himanshu34562.study.documents;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * All SQL for the documents table. Every read filters by owner_id in SQL, so a query can't
 * return another user's row even if a caller forgets to check: ownership is enforced at the
 * lowest layer, not left to each controller.
 */
@Repository
class DocumentRepository {

    private static final String COLUMNS =
            "id, owner_id, filename, content_type, size_bytes, sha256, storage_key, status, failure_reason, attempt, created_at";

    private static final RowMapper<Document> DOCUMENT_ROW = (rs, rowNum) -> new Document(
            rs.getObject("id", UUID.class),
            rs.getObject("owner_id", UUID.class),
            rs.getString("filename"),
            rs.getString("content_type"),
            rs.getLong("size_bytes"),
            rs.getString("sha256"),
            rs.getString("storage_key"),
            rs.getString("status"),
            rs.getString("failure_reason"),
            rs.getInt("attempt"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    DocumentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A fresh time-ordered id from Postgres, taken before insert because it names the file. */
    UUID nextId() {
        return jdbc.queryForObject("SELECT uuidv7()", UUID.class);
    }

    Document insert(UUID id, UUID ownerId, String filename, String contentType, long sizeBytes,
            String sha256, String storageKey) {
        return jdbc.queryForObject("""
                INSERT INTO documents (id, owner_id, filename, content_type, size_bytes, sha256, storage_key)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                RETURNING\s""" + COLUMNS,
                DOCUMENT_ROW, id, ownerId, filename, contentType, sizeBytes, sha256, storageKey);
    }

    /** The document if it exists AND belongs to ownerId; empty otherwise (callers answer 404). */
    Optional<Document> findByIdAndOwner(UUID id, UUID ownerId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM documents WHERE id = ? AND owner_id = ?",
                DOCUMENT_ROW, id, ownerId).stream().findFirst();
    }

    /**
     * One page of the owner's documents, newest first. Keyset pagination: "rows older than
     * `before`" (id < before) instead of OFFSET, so page 50 costs the same as page 1 (an index
     * seek on (owner_id, id DESC)) and rows inserted meanwhile never shift or repeat a page.
     */
    List<Document> listByOwner(UUID ownerId, UUID before, int limit) {
        if (before == null) {
            return jdbc.query("SELECT " + COLUMNS
                    + " FROM documents WHERE owner_id = ? ORDER BY id DESC LIMIT ?",
                    DOCUMENT_ROW, ownerId, limit);
        }
        return jdbc.query("SELECT " + COLUMNS
                + " FROM documents WHERE owner_id = ? AND id < ? ORDER BY id DESC LIMIT ?",
                DOCUMENT_ROW, ownerId, before, limit);
    }

    /**
     * Deletes the row (chunks and notifications go with it: ON DELETE CASCADE) and returns where its
     * file is. Empty if it is PROCESSING: the worker is still reading the file and adding chunks.
     */
    Optional<String> deleteUnlessProcessing(UUID id, UUID ownerId) {
        return jdbc.queryForList("""
                DELETE FROM documents WHERE id = ? AND owner_id = ? AND status <> 'PROCESSING'
                RETURNING storage_key""", String.class, id, ownerId).stream().findFirst();
    }

    // --- processing: no owner here, the ingestion worker acts for the system, not for a user ---

    /**
     * UPLOADED -> PROCESSING. The check and the change are one statement, so if two workers try at
     * once, exactly one gets the row back; the other gets empty. takeOver also accepts PROCESSING.
     */
    Optional<Document> claim(UUID id, boolean takeOver) {
        return jdbc.query("""
                UPDATE documents SET status = 'PROCESSING', attempt = attempt + 1, claimed_at = now()
                WHERE id = ? AND (status = 'UPLOADED' OR (? AND status = 'PROCESSING')) RETURNING\s""" + COLUMNS,
                DOCUMENT_ROW, id, takeOver).stream().findFirst();
    }

    /** PROCESSING -> READY or FAILED, only for the newest attempt. */
    boolean finish(UUID id, int attempt, String status, String failureReason) {
        return jdbc.update("""
                UPDATE documents SET status = ?, failure_reason = ?
                WHERE id = ? AND attempt = ? AND status = 'PROCESSING'""", status, failureReason, id, attempt) == 1;
    }

    Optional<Document> giveUp(UUID id, String failureReason) {
        return jdbc.query("""
                UPDATE documents SET status = 'FAILED', failure_reason = ?
                WHERE id = ? AND status IN ('UPLOADED', 'PROCESSING') RETURNING\s""" + COLUMNS,
                DOCUMENT_ROW, failureReason, id).stream().findFirst();
    }

    /** FAILED -> UPLOADED, for another try. False if it wasn't FAILED. */
    boolean requeueFailed(UUID id, UUID ownerId) {
        return jdbc.update("""
                UPDATE documents SET status = 'UPLOADED', failure_reason = NULL, queued_at = NULL
                WHERE id = ? AND owner_id = ? AND status = 'FAILED'""", id, ownerId) == 1;
    }

    List<UUID> findUnsent(int limit) {
        return jdbc.queryForList("""
                SELECT id FROM documents WHERE status = 'UPLOADED' AND queued_at IS NULL
                ORDER BY id LIMIT ?""", UUID.class, limit);
    }

    void markSent(UUID id) {
        jdbc.update("UPDATE documents SET queued_at = now() WHERE id = ?", id);
    }

    int requeueLost(Duration after) {
        return jdbc.update("""
                UPDATE documents SET status = 'UPLOADED', queued_at = NULL
                WHERE (status = 'UPLOADED' AND queued_at < now() - make_interval(secs => ?))
                   OR (status = 'PROCESSING' AND coalesce(claimed_at, created_at) < now() - make_interval(secs => ?))""",
                after.toSeconds(), after.toSeconds());
    }

    /** id -> filename */
    Map<UUID, String> findReady(UUID ownerId) {
        Map<UUID, String> ready = new HashMap<>();
        jdbc.query("SELECT id, filename FROM documents WHERE owner_id = ? AND status = 'READY'",
                rs -> { ready.put(rs.getObject("id", UUID.class), rs.getString("filename")); }, ownerId);
        return ready;
    }
}
