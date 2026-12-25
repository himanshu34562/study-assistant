package io.github.himanshu34562.study.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Slice test: @WebMvcTest starts only the web layer (this controller + Spring MVC), with no
 * Tomcat and no network. MockMvcTester sends fake requests through the real DispatcherServlet
 * and checks the responses with AssertJ, so it is fast and tests exactly the routing and JSON.
 * (Boot 4 moved @WebMvcTest to the org.springframework.boot.webmvc.test.autoconfigure package.)
 */
@WebMvcTest(HealthController.class)
class HealthControllerTest {

    // Field injection is fine in tests: Spring fills it with the MockMvcTester bean.
    @Autowired
    private MockMvcTester mvc;

    @Test
    void healthReturnsUp() {
        assertThat(mvc.get().uri("/health"))
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                // Lenient: compares JSON structure and values, ignoring spacing and key order.
                .bodyJson().isLenientlyEqualTo("{\"status\":\"UP\"}");
    }

    @Test
    void unknownPathIs404() {
        assertThat(mvc.get().uri("/nope")).hasStatus(HttpStatus.NOT_FOUND);
    }
}
