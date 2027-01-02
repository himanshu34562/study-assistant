package io.github.himanshu34562.study.agent;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** SQL for stored summaries (V9). The caller checks whose document it is. */
@Repository
class SummaryRepository {

    private final JdbcTemplate jdbc;

    SummaryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<String> find(UUID documentId, String version) {
        return jdbc.queryForList("SELECT content FROM summaries WHERE document_id = ? AND version = ?",
                String.class, documentId, version).stream().findFirst();
    }

    void save(UUID documentId, String version, String content, String model) {
        jdbc.update("""
                INSERT INTO summaries (document_id, version, content, model) VALUES (?, ?, ?, ?)
                ON CONFLICT (document_id) DO UPDATE SET version = excluded.version, content = excluded.content,
                    model = excluded.model, created_at = now()""", documentId, version, content, model);
    }
}
