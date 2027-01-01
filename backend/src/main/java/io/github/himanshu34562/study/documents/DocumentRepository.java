package io.github.himanshu34562.study.documents;

import java.time.OffsetDateTime;
import java.util.List;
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
            "id, owner_id, filename, content_type, size_bytes, sha256, storage_key, status, created_at";

    private static final RowMapper<Document> DOCUMENT_ROW = (rs, rowNum) -> new Document(
            rs.getObject("id", UUID.class),
            rs.getObject("owner_id", UUID.class),
            rs.getString("filename"),
            rs.getString("content_type"),
            rs.getLong("size_bytes"),
            rs.getString("sha256"),
            rs.getString("storage_key"),
            rs.getString("status"),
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
}
