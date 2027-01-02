package io.github.himanshu34562.study;

import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import io.github.himanshu34562.study.common.HealthController;

/**
 * Full-context test against a real Postgres (Testcontainers): starts the whole application
 * context as main() would, checks that component scanning reaches the modules, and proves the
 * app's own connection pool reaches Postgres with pgvector installed.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)  // adds the pgvector container bean to this context
class StudyApplicationTest {

    // The application context is Spring's container holding every bean.
    @Autowired
    private ApplicationContext context;

    // The app's own JdbcTemplate, using the same HikariCP pool the real app uses.
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void contextStartsAndFindsTheHealthController() {
        assertThat(context.getBean(HealthController.class)).isNotNull();
    }

    @Test
    void connectsToPostgresWithPgvector() {
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");

        // <=> is pgvector's cosine distance (1 - cosine similarity); perpendicular vectors give 1.
        Double distance = jdbc.queryForObject("SELECT '[1,0]'::vector <=> '[0,1]'::vector", Double.class);

        assertThat(distance).isEqualTo(1.0);
    }

    
    @Test
    void healthReportsDatabaseUp() {
        // Real controller, real (Testcontainers) database: no mocks in this test.
        HealthController.Health health = context.getBean(HealthController.class).health().getBody();

        assertThat(health.status()).isEqualTo("UP");
        assertThat(health.database()).isEqualTo("UP");
        assertThat(health.commit()).isNotBlank();  // "unknown" in a copy without .git
        assertThat(health.builtAt()).isAfter(Instant.now().minus(Duration.ofDays(30)));  // once it said 1980
    }
        @Test
    @Transactional  // rolled back at the end: the shared test database stays clean
    void usersTableRejectsTheSameEmailInAnotherCase() {
        // RETURNING id hands back the id Postgres generated with uuidv7().
        UUID id = jdbc.queryForObject(
                "INSERT INTO users (email, password_hash) VALUES (?, ?) RETURNING id",
                UUID.class, "Asha@Example.com", "not-a-real-hash");
        assertThat(id.version()).isEqualTo(7);

        // Same email, different capitals: the lower(email) unique index must reject it.
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO users (email, password_hash) VALUES (?, ?)",
                "asha@example.com", "not-a-real-hash"))
                .isInstanceOf(DuplicateKeyException.class);
    }

}
