package io.github.himanshu34562.study.agent;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** SQL for the revision list (V7). Every statement filters by user. */
@Repository
class RevisionRepository {

    private static final String COLUMNS = "id, topic, note, done_at IS NOT NULL AS done, created_at";
    private static final RowMapper<RevisionItem> ROW = (rs, rowNum) -> new RevisionItem(
            rs.getObject("id", UUID.class), rs.getString("topic"), rs.getString("note"), rs.getBoolean("done"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    RevisionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Empty if the topic is already open, in any capitalisation. */
    Optional<RevisionItem> add(UUID userId, String topic, String note) {
        return jdbc.query("""
                INSERT INTO revision_items (user_id, topic, note) VALUES (?, ?, ?)
                ON CONFLICT (user_id, lower(topic)) WHERE done_at IS NULL DO NOTHING
                RETURNING\s""" + COLUMNS, ROW, userId, topic, note).stream().findFirst();
    }

    /** Open ones first, each part newest first. */
    List<RevisionItem> find(UUID userId, int limit) {
        return jdbc.query("SELECT " + COLUMNS + " FROM revision_items WHERE user_id = ? "
                + "ORDER BY done_at IS NOT NULL, id DESC LIMIT ?", ROW, userId, limit);
    }

    /** Empty if it isn't the user's. DuplicateKeyException when reopening a topic that is open again. */
    Optional<RevisionItem> setDone(UUID userId, UUID id, boolean done) {
        return jdbc.query("UPDATE revision_items SET done_at = CASE WHEN ? THEN coalesce(done_at, now()) END "
                + "WHERE id = ? AND user_id = ? RETURNING " + COLUMNS, ROW, done, id, userId).stream().findFirst();
    }

    boolean delete(UUID userId, UUID id) {
        return jdbc.update("DELETE FROM revision_items WHERE id = ? AND user_id = ?", id, userId) == 1;
    }
}
