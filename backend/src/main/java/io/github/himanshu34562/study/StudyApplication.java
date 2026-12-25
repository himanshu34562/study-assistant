package io.github.himanshu34562.study;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;


/**
 * Entry point of the Spring Boot app (the modular monolith).
 *
 * Lives in the ROOT package on purpose: component scanning starts here and covers every
 * package below it (auth, documents, ingestion, chat, agent, notification, common), so any
 * @RestController/@Service/@Component in those modules is found automatically. Moving this
 * class into a sub-package would silently hide the modules outside it.
 *
 * The spring-boot-maven-plugin picks this class as the fat jar's main class because it has
 * @SpringBootApplication (AskNotes also has a main, but no annotation).
 */
// @SpringBootApplication = @Configuration (may define beans) + @ComponentScan (this package
// and below) + @EnableAutoConfiguration (configure Tomcat, Spring MVC, Jackson, ... from the
// classpath with defaults).
@SpringBootApplication
public class StudyApplication {
    // Builds all beans, starts embedded Tomcat on port 8080 and keeps serving until Ctrl+C.
    // StudyApplication.class is a class literal: tells Spring where to start scanning.
    // args are passed on so settings can be overridden, e.g. --server.port=8081.
    public static void main(String[] args) {
        SpringApplication.run(StudyApplication.class, args);
    }
}
