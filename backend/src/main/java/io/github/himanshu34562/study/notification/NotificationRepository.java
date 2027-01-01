package io.github.himanshu34562.study.notification;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** SQL for the notifications table (V4). Every read is limited to one user. */
@Repository
class NotificationRepository {

    private static final String COLUMNS = "id, user_id, type, document_id, message, created_at";

    private static final RowMapper<Notification> ROW = (rs, rowNum) -> new Notification(
            rs.getObject("id", UUID.class),
            rs.getObject("user_id", UUID.class),
            rs.getString("type"),
            rs.getObject("document_id", UUID.class),
            rs.getString("message"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    NotificationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Notification save(UUID userId, String type, UUID documentId, String message) {
        return jdbc.queryForObject("INSERT INTO notifications (user_id, type, document_id, message) "
                + "VALUES (?, ?, ?, ?) RETURNING " + COLUMNS, ROW, userId, type, documentId, message);
    }

    List<Notification> findNewest(UUID userId, int limit) {
        return jdbc.query("SELECT " + COLUMNS + " FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT ?",
                ROW, userId, limit);
    }

    /** What came after the last one the client saw, oldest first. */
    List<Notification> findAfter(UUID userId, UUID lastSeen, int limit) {
        return jdbc.query("SELECT " + COLUMNS + " FROM notifications WHERE user_id = ? AND id > ? "
                + "ORDER BY id LIMIT ?", ROW, userId, lastSeen, limit);
    }
}
