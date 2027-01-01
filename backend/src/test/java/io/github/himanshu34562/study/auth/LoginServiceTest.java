package io.github.himanshu34562.study.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.spy;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Unit test: repository and token service are mocks; BCrypt is real (strength 4, fast) and
 * wrapped in a Mockito spy so we can check it ran even for an unknown email.
 */
@ExtendWith(MockitoExtension.class)
class LoginServiceTest {

    private static final UUID ID = UUID.fromString("01a2b24b-6f0e-78f2-816c-d035f8d2cfca");

    @Mock
    private UserRepository users;

    @Mock
    private TokenService tokens;

    // spy: a real object whose calls Mockito records (unlike @Mock, nothing is faked).
    private final PasswordEncoder encoder = spy(new BCryptPasswordEncoder(4));

    private LoginService service;
    private User asha;

    @BeforeEach
    void setUp() {
        service = new LoginService(users, encoder, tokens);
        asha = new User(ID, "asha@example.com", encoder.encode("correct horse battery"), Instant.now());
    }

    @Test
    void rightPasswordIssuesATokenForThatUser() {
        given(users.findByEmail("asha@example.com")).willReturn(Optional.of(asha));
        TokenService.AccessToken token = new TokenService.AccessToken("t", 3600);
        given(tokens.issue(ID)).willReturn(token);

        assertThat(service.login(" asha@example.com ", "correct horse battery")).isSameAs(token);
    }

    @Test
    void wrongPasswordIsInvalidCredentials() {
        given(users.findByEmail("asha@example.com")).willReturn(Optional.of(asha));

        assertThatThrownBy(() -> service.login("asha@example.com", "wrong password"))
                .isInstanceOf(InvalidCredentialsException.class);
        then(tokens).shouldHaveNoInteractions();
    }

    @Test
    void unknownEmailIsTheSameErrorAndStillRunsBcrypt() {
        given(users.findByEmail("nobody@example.com")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.login("nobody@example.com", "whatever password"))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
        // The dummy-hash check ran, so this path costs as much time as a wrong password.
        then(encoder).should().matches(eq("whatever password"), anyString());
        then(tokens).shouldHaveNoInteractions();
    }
}
