package io.github.himanshu34562.study.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import io.github.himanshu34562.study.common.SecurityConfig;

/**
 * Web slice: real Spring MVC, Jackson and validation; SignupService is a mock, so no database.
 * Checks the HTTP contract: status codes, JSON shape, and that bad input never reaches the service.
 */
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)  // @WebMvcTest doesn't load @Configuration classes by itself
class AuthControllerTest {

    // Fixed id so the expected JSON is known in advance.
    private static final UUID ID = UUID.fromString("019b5a3c-0000-7000-8000-000000000001");

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private SignupService signupService;

    @Test
    void signupReturns201WithIdAndEmail() {
        given(signupService.signUp("asha@example.com", "correct horse battery"))
                .willReturn(new User(ID, "asha@example.com", "$2a$10$hash", Instant.now()));

        assertThat(mvc.post().uri("/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "asha@example.com", "password": "correct horse battery"}
                        """))
                .hasStatus(HttpStatus.CREATED)
                // Strict: exactly these two fields. Proves passwordHash is not in the response.
                .bodyJson().isStrictlyEqualTo("""
                        {"id": "019b5a3c-0000-7000-8000-000000000001", "email": "asha@example.com"}
                        """);
    }

    @Test
    void invalidEmailIs400AndNeverReachesTheService() {
        assertThat(mvc.post().uri("/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "not-an-email", "password": "correct horse battery"}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);

        then(signupService).shouldHaveNoInteractions();
    }

    @Test
    void shortPasswordIs400() {
        assertThat(mvc.post().uri("/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "asha@example.com", "password": "short"}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void validationErrorsListEveryBadField() {
        assertThat(mvc.post().uri("/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "not-an-email", "password": "short"}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                // Both problems in one answer, sorted by field name.
                .bodyJson().isLenientlyEqualTo("""
                        {"status": 400, "title": "Bad Request", "detail": "Some fields are invalid.",
                         "errors": [
                           {"field": "email", "message": "must be a well-formed email address"},
                           {"field": "password", "message": "must be at least 8 characters"}
                         ]}
                        """);
    }

    @Test
    void takenEmailIs409() {
        // Act like SignupService found the email taken (cause not needed here).
        given(signupService.signUp(anyString(), anyString()))
                .willThrow(new EmailTakenException("asha@example.com", null));

        assertThat(mvc.post().uri("/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "asha@example.com", "password": "correct horse battery"}
                        """))
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {"status": 409, "title": "Email already registered",
                         "detail": "An account with this email already exists.", "instance": "/auth/signup"}
                        """);
    }

    @Test
    void passwordOver72BytesIs400() {
        String tooLong = "é".repeat(37);  // 37 characters, 74 bytes in UTF-8: @Size alone would allow it
        assertThat(mvc.post().uri("/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"asha@example.com\", \"password\": \"" + tooLong + "\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                // Reported under "password" now, and once (lenient still requires the same array length).
                .bodyJson().isLenientlyEqualTo("""
                        {"errors": [{"field": "password", "message": "must be at most 72 bytes in UTF-8"}]}
                        """);

        then(signupService).shouldHaveNoInteractions();
    }

    @Test
    void passwordOfExactly72BytesIsAccepted() {
        String longest = "é".repeat(36);  // 36 characters, exactly 72 bytes: the boundary is allowed
        given(signupService.signUp(anyString(), anyString()))
                .willReturn(new User(ID, "asha@example.com", "$2a$10$hash", Instant.now()));

        assertThat(mvc.post().uri("/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"asha@example.com\", \"password\": \"" + longest + "\"}"))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void missingBodyIs400() {
        assertThat(mvc.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }
}
