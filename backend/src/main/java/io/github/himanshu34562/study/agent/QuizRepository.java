package io.github.himanshu34562.study.agent;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** SQL for quizzes and their questions (V8). */
@Repository
class QuizRepository {

    /** One line of the list. */
    record Entry(UUID id, String title, int questions, Instant createdAt) {}

    private final JdbcTemplate jdbc;

    QuizRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** All or nothing. Returns the quiz's id. */
    @Transactional
    UUID save(UUID userId, String title, List<Quiz.Question> questions) {
        UUID id = jdbc.queryForObject("INSERT INTO quizzes (user_id, title) VALUES (?, ?) RETURNING id",
                UUID.class, userId, title);
        jdbc.batchUpdate("""
                INSERT INTO quiz_questions (quiz_id, number, question, options, correct, explanation, filename, page, snippet)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", questions.stream().map(q -> new Object[] {id, q.number(),
                        q.question(), q.options().toArray(String[]::new), q.correct(), q.explanation(),
                        q.filename(), q.page(), q.snippet()}).toList());
        return id;
    }

    List<Entry> findNewest(UUID userId, int limit) {
        return jdbc.query("""
                SELECT id, title, created_at, (SELECT count(*) FROM quiz_questions WHERE quiz_id = quizzes.id) AS questions
                FROM quizzes WHERE user_id = ? ORDER BY id DESC LIMIT ?""",
                (rs, rowNum) -> new Entry(rs.getObject("id", UUID.class), rs.getString("title"), rs.getInt("questions"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()), userId, limit);
    }

    Optional<Quiz> find(UUID userId, UUID id) {
        List<Quiz.Question> questions = jdbc.query("""
                SELECT number, question, options, correct, explanation, filename, page, snippet
                FROM quiz_questions WHERE quiz_id = ? ORDER BY number""",
                (rs, rowNum) -> new Quiz.Question(rs.getInt("number"), rs.getString("question"),
                        List.of((String[]) rs.getArray("options").getArray()), rs.getInt("correct"),
                        rs.getString("explanation"), rs.getString("filename"), rs.getInt("page"), rs.getString("snippet")), id);
        return jdbc.query("SELECT title, created_at FROM quizzes WHERE id = ? AND user_id = ?",
                (rs, rowNum) -> new Quiz(id, rs.getString("title"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant(), questions), id, userId)
                .stream().findFirst();
    }

    boolean delete(UUID userId, UUID id) {
        return jdbc.update("DELETE FROM quizzes WHERE id = ? AND user_id = ?", id, userId) == 1;
    }
}
