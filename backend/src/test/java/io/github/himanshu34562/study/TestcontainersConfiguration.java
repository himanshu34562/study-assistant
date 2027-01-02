package io.github.himanshu34562.study;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Test-only beans: a throwaway pgvector Postgres, a RabbitMQ and a Redis in Docker, started by Testcontainers.
 * @ServiceConnection points the app's datasource at it (random port, generated password),
 * replacing the Compose database from application.yml. Spring caches test contexts, so all test
 * classes that @Import this share one context and one container per test run.
 */
@TestConfiguration(proxyBeanMethods = false)  // test-only; no proxy needed (no @Bean calls another)
public class TestcontainersConfiguration {

    // Same image as compose.yaml. The Postgres module checks the image name, so we declare that
    // pgvector/pgvector can stand in for the official "postgres" image.
    static final DockerImageName PGVECTOR =
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg18").asCompatibleSubstituteFor("postgres");

    // @Bean: Spring calls this once and manages the result (starts it before use, stops it at the end).
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(PGVECTOR);  // Testcontainers 2.x package: org.testcontainers.postgresql
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbit() {
        return new RabbitMQContainer("rabbitmq:4.4.2-alpine");  // same as compose.yaml
    }

    // No Redis class in Testcontainers itself, so a generic container; "redis" tells Boot what it is.
    @Bean
    @ServiceConnection("redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    }
}
