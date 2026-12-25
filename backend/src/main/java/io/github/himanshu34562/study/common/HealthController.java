package io.github.himanshu34562.study.common;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * App-wide liveness check: GET /health returns 200 with {"status":"UP"} while the app runs.
 * Used by people (curl), scripts, and later Docker/Compose health checks.
 *
 * Hand-written on purpose to show a plain controller; Spring Boot Actuator's /actuator/health
 * (with database checks) may come in Phase 7. Lives in 'common' because it belongs to no module.
 */
// @RestController: a bean found by component scanning (it is below StudyApplication's package),
// and every method's return value is written as the response body (JSON via Jackson).
@RestController
public class HealthController {
    // Response body (a DTO). Jackson reads the record components, so this becomes {"status":"UP"}:
    // type-checked, no hand-built JSON strings. Compiled to HealthController$Health.class.
    public record Health(String status) {}

    // Routes GET /health here (DispatcherServlet matches the path). 200 OK is the default status.
    @GetMapping("/health")
    public Health health(){
        return new Health("UP");
    }
}
