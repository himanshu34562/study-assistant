package io.github.himanshu34562.study.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Unit test: no Spring, no database. UserRepository is a Mockito mock with scripted answers;
 * the real SQL is covered by UserRepositoryTest (Testcontainers).
 */
@ExtendWith(MockitoExtension.class)
class SignupServiceTest {

    @Mock
    private UserRepository users;

    // Real BCrypt, but strength 4 (about 2 ms) instead of 10 (about 120 ms) to keep tests fast.
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private SignupService service;

    @BeforeEach
    void setUp() {
        service = new SignupService(users, encoder);  // plain constructor call: no Spring needed
    }

    @Test
    void storesABcryptHashNotThePassword() {
        // The mock "saves" whatever it is given and hands it back as a User.
        given(users.insert(anyString(), anyString())).willAnswer(call -> new User(
                UUID.randomUUID(), call.getArgument(0), call.getArgument(1), Instant.now()));

        User user = service.signUp("asha@example.com", "correct horse battery");

        assertThat(user.passwordHash())
                .isNotEqualTo("correct horse battery")
                .startsWith("$2a$");  // BCrypt version prefix
        assertThat(encoder.matches("correct horse battery", user.passwordHash())).isTrue();
    }

    @Test
    void stripsSpacesAroundTheEmail() {
        given(users.insert(anyString(), anyString())).willAnswer(call -> new User(
                UUID.randomUUID(), call.getArgument(0), call.getArgument(1), Instant.now()));

        service.signUp("  asha@example.com \n", "correct horse battery");

        // Check what the service passed to the repository.
        then(users).should().insert(eq("asha@example.com"), anyString());
    }

    @Test
    void duplicateEmailBecomesEmailTaken() {
        // Act like the unique index rejected the insert.
        given(users.insert(anyString(), anyString()))
                .willThrow(new DuplicateKeyException("users_email_lower_key"));

        assertThatThrownBy(() -> service.signUp("asha@example.com", "correct horse battery"))
                .isInstanceOf(EmailTakenException.class)
                .hasMessageContaining("asha@example.com")
                .hasCauseInstanceOf(DuplicateKeyException.class);  // original error kept
    }
}
