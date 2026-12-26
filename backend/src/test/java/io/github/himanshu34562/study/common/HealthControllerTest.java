package io.github.himanshu34562.study.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Web slice test: only the web layer (this controller + Spring MVC), no database. The controller
 * needs a JdbcTemplate, so @MockitoBean supplies a Mockito mock whose answers each test scripts.
 * That lets us test the 503 path without breaking a real database.
 */
@WebMvcTest(HealthController.class)
class HealthControllerTest {

    @Autowired
    private MockMvcTester mvc;

    // A mock JdbcTemplate placed in the test context; it is what the controller receives.
    @MockitoBean
    private JdbcTemplate jdbc;

    @Test
    void healthIsUpWhenDatabaseAnswers() {
        // Script the mock: the database "answers" SELECT 1 with 1.
        given(jdbc.queryForObject("SELECT 1", Integer.class)).willReturn(1);

        assertThat(mvc.get().uri("/health"))
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson().isLenientlyEqualTo("{\"status\":\"UP\",\"database\":\"UP\"}");
    }

    @Test
    void healthIs503WhenDatabaseFails() {
        // Script the mock: the database cannot be reached.
        given(jdbc.queryForObject("SELECT 1", Integer.class))
                .willThrow(new DataAccessResourceFailureException("connection refused"));

        assertThat(mvc.get().uri("/health"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .bodyJson().isLenientlyEqualTo("{\"status\":\"DOWN\",\"database\":\"DOWN\"}");
    }

        @Test
    void wrongMethodIs405ProblemDetail() {
        // /health only accepts GET; Spring answers 405 in the standard error shape.
        assertThat(mvc.post().uri("/health"))
                .hasStatus(HttpStatus.METHOD_NOT_ALLOWED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("{\"status\":405,\"title\":\"Method Not Allowed\"}");
    }

    @Test
    void unknownPathIs404ProblemDetail() {
        // Lenient: checks only these fields; "detail" wording is Spring's and may change.
        assertThat(mvc.get().uri("/nope"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("{\"status\":404,\"title\":\"Not Found\",\"instance\":\"/nope\"}");
    }
}
