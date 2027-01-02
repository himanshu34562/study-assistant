package io.github.himanshu34562.study.common;

import java.time.Instant;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * App-wide health check: GET /health returns 200 {"status":"UP","database":"UP",...} when Postgres
 * answers SELECT 1, otherwise 503 with DOWN. "commit" and "builtAt" say which build is answering.
 *
 * Checks what the app depends on, so the answer is honest. Tools act on the status code: Docker
 * or Kubernetes can restart the container, a load balancer stops sending traffic. Strictly this
 * is a readiness check ("can I serve requests?"); liveness vs readiness comes in Phase 7.
 * Lives in 'common' because it belongs to no module; found by component scanning.
 */
@RestController
public class HealthController {

    // Response body (DTO). Each component becomes a JSON key: renaming one changes the API.
    public record Health(String status, String database, String commit, Instant builtAt) {}

    private final JdbcTemplate jdbc;
    private final String commit;
    private final Instant builtAt;

    // Constructor injection: Spring sees the constructor needs a JdbcTemplate and passes in the
    // bean that Boot's JDBC auto-configuration built from application.yml. With only one
    // constructor no annotation is needed. Spring matches by type, so the parameter name is ours.
    // ObjectProvider = "if there is one": the build files behind these two beans are missing when
    // the app is started from an IDE or built from a copy without .git.
    public HealthController(JdbcTemplate jdbc, ObjectProvider<GitProperties> git, ObjectProvider<BuildProperties> build) {
        this.jdbc = jdbc;
        this.commit = commitOf(git.getIfAvailable());
        BuildProperties info = build.getIfAvailable();
        this.builtAt = info == null ? null : info.getTime();
    }

    // "-dirty": built with changes that were not committed, so the commit alone doesn't describe it.
    static String commitOf(GitProperties git) {
        if (git == null || git.getShortCommitId() == null) {
            return "unknown";
        }
        return git.getShortCommitId() + ("true".equals(git.get("dirty")) ? "-dirty" : "");
    }

    @GetMapping("/health")
    public ResponseEntity<Health> health() {  // ResponseEntity lets us choose the status code
        if (databaseIsUp()) {
            return ResponseEntity.ok(new Health("UP", "UP", commit, builtAt));
        }
        // 503: tools (Docker, load balancers) treat this as "not ready".
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Health("DOWN", "DOWN", commit, builtAt));
    }

    // Cheapest possible query. Borrows a connection from the HikariCP pool; if Postgres does not
    // answer, the pool gives up after connection-timeout (3 s, application.yml), so /health never hangs long.
    // Catches only DataAccessException: Spring's unchecked, database-neutral wrapper around
    // JDBC's checked SQLException. Our own bugs (e.g. a NullPointerException) still fail loudly.
    private boolean databaseIsUp() {
        try {
            Integer one = jdbc.queryForObject("SELECT 1", Integer.class);  // Integer: may be null
            return one != null && one == 1;  // check null first: unboxing null would throw
        } catch (DataAccessException e) {
            return false;
        }
    }
}
