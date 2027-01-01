package io.github.himanshu34562.study.chat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** SQL for conversations, messages and citations (V6). Callers check ownership with exists(). */
@Repository
class ConversationRepository {

    /** One line of the conversation list. */
    record Conversation(UUID id, String title, Instant createdAt) {}

    private final JdbcTemplate jdbc;

    ConversationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    boolean exists(UUID conversationId, UUID userId) {
        return jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM conversations WHERE id = ? AND user_id = ?)",
                Boolean.class, conversationId, userId);
    }

    List<Conversation> findNewest(UUID userId, int limit) {
        return jdbc.query("SELECT id, title, created_at FROM conversations WHERE user_id = ? ORDER BY id DESC LIMIT ?",
                (rs, rowNum) -> new Conversation(rs.getObject("id", UUID.class), rs.getString("title"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()), userId, limit);
    }

    /** The newest messages, returned oldest first. */
    List<ChatMessage> findMessages(UUID conversationId, int limit) {
        Map<UUID, List<Citation>> citations = new HashMap<>();
        jdbc.query("""
                SELECT c.message_id, c.number, c.document_id, c.filename, c.page, c.snippet
                FROM citations c JOIN messages m ON m.id = c.message_id
                WHERE m.conversation_id = ? ORDER BY c.number""",
                rs -> {
                    citations.computeIfAbsent(rs.getObject("message_id", UUID.class), id -> new ArrayList<>())
                            .add(new Citation(rs.getInt("number"), rs.getObject("document_id", UUID.class),
                                    rs.getString("filename"), rs.getInt("page"), rs.getString("snippet")));
                }, conversationId);
        return jdbc.query("SELECT id, role, content, created_at FROM messages WHERE conversation_id = ? "
                        + "ORDER BY id DESC LIMIT ?",
                (rs, rowNum) -> new ChatMessage(rs.getObject("id", UUID.class), rs.getString("role"),
                        rs.getString("content"), citations.getOrDefault(rs.getObject("id", UUID.class), List.of()),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()),
                conversationId, limit).reversed();
    }

    /**
     * Stores a question with its answer, both or neither; conversationId null starts a new
     * conversation. Returns the conversation's id.
     */
    @Transactional
    UUID saveExchange(UUID conversationId, UUID userId, String title, String question, Answer answer) {
        UUID id = conversationId != null ? conversationId : jdbc.queryForObject(
                "INSERT INTO conversations (user_id, title) VALUES (?, ?) RETURNING id", UUID.class, userId, title);
        jdbc.update("INSERT INTO messages (conversation_id, role, content) VALUES (?, 'USER', ?)", id, question);
        UUID messageId = jdbc.queryForObject("INSERT INTO messages (conversation_id, role, content, model) "
                + "VALUES (?, 'ASSISTANT', ?, ?) RETURNING id", UUID.class, id, answer.text(), answer.model());
        jdbc.batchUpdate("INSERT INTO citations (message_id, number, document_id, filename, page, snippet) "
                + "VALUES (?, ?, ?, ?, ?, ?)", answer.citations().stream()
                        .map(c -> new Object[] {messageId, c.number(), c.documentId(), c.filename(), c.page(), c.snippet()})
                        .toList());
        return id;
    }
}
