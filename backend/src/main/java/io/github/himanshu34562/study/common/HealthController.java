package io.github.himanshu34562.study.common;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;


/**
 * App-wide health check: GET /health returns 200 {"status":"UP","database":"UP"} when Postgres
 * answers SELECT 1, otherwise 503 {"status":"DOWN","database":"DOWN"}.
 *
 * Checks what the app depends on, so the answer is honest. Tools act on the status code: Docker
 * or Kubernetes can restart the container, a load balancer stops sending traffic. Strictly this
 * is a readiness check ("can I serve requests?"); liveness vs readiness comes in Phase 7.
 * Lives in 'common' because it belongs to no module; found by component scanning.
 */
@RestController
public class HealthController {

    // Response body (DTO). Each component becomes a JSON key: renaming one changes the API.
    public record Health(String status, String database) {}
    private final JdbcTemplate jdbc;

    // Constructor injection: Spring sees the constructor needs a JdbcTemplate and passes in the
    // bean that Boot's JDBC auto-configuration built from application.yml. With only one
    // constructor no annotation is needed. Spring matches by type, so the parameter name is ours.
    public HealthController(JdbcTemplate jdbc){
        this.jdbc = jdbc;
    }

    @GetMapping("/health")
    public ResponseEntity<Health> health() {  // ResponseEntity lets us choose the status code
        if (databaseIsUp()) {
            return ResponseEntity.ok(new Health("UP", "UP"));
        }
        // 503: tools (Docker, load balancers) treat this as "not ready".
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Health("DOWN", "DOWN"));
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
