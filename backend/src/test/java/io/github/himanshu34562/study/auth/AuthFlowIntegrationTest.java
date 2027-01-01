package io.github.himanshu34562.study.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;

import io.github.himanshu34562.study.TestcontainersConfiguration;
import io.github.himanshu34562.study.common.JwtProperties;
import io.github.himanshu34562.study.common.JwtTestSupport;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole auth flow through the real app: security filters, controllers, services, BCrypt,
 * JWT and the Testcontainers Postgres. No mocks. MockMvc runs in the test's thread, so
 * @Transactional rolls back the users these tests create.
 */
@SpringBootTest
@AutoConfigureMockMvc  // MockMvc over the full context (not a slice)
@Import(TestcontainersConfiguration.class)
@Transactional
class AuthFlowIntegrationTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private JwtEncoder encoder;  // the app's own encoder: lets a test craft an expired token

    @Autowired
    private JwtProperties jwtProperties;

    private static String freshEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";  // unique per test
    }

    private MvcTestResult signup(String email) {
        return mvc.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"" + email + "\", \"password\": \"" + PASSWORD + "\"}")
                .exchange();
    }

    private MvcTestResult login(String email, String password) {
        return mvc.post().uri("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}")
                .exchange();
    }

    private String accessTokenOf(MvcTestResult loginResult) throws Exception {
        return json.readValue(loginResult.getResponse().getContentAsString(), TokenResponse.class)
                .accessToken();
    }

    private MvcTestResult me(String token) {
        return mvc.get().uri("/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    @Test
    void signupThenLoginThenMe() throws Exception {
        String email = freshEmail();
        assertThat(signup(email)).hasStatus(HttpStatus.CREATED);

        MvcTestResult loggedIn = login(email, PASSWORD);
        assertThat(loggedIn).hasStatus(HttpStatus.OK);
        String token = accessTokenOf(loggedIn);

        assertThat(me(token))
                .hasStatus(HttpStatus.OK)
                .bodyJson().extractingPath("$.email").isEqualTo(email);
    }

    @Test
    void loginAcceptsTheEmailInAnotherCase() throws Exception {
        String email = freshEmail();
        signup(email);

        assertThat(login(email.toUpperCase(), PASSWORD)).hasStatus(HttpStatus.OK);
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSameAnswer() throws Exception {
        String email = freshEmail();
        signup(email);

        MvcTestResult wrongPassword = login(email, "not the password");
        MvcTestResult unknownEmail = login(freshEmail(), PASSWORD);

        assertThat(wrongPassword).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail).hasStatus(HttpStatus.UNAUTHORIZED);
        // Byte-for-byte identical bodies: nothing tells an attacker which accounts exist.
        assertThat(wrongPassword.getResponse().getContentAsString())
                .isEqualTo(unknownEmail.getResponse().getContentAsString());
    }

    @Test
    void meWithoutTokenIs401() {
        assertThat(mvc.get().uri("/me"))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader("WWW-Authenticate", "Bearer");
    }

    @Test
    void meWithGarbageTokenIs401InvalidToken() {
        assertThat(me("not-a-jwt"))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader("WWW-Authenticate", "Bearer error=\"invalid_token\"")
                .bodyJson().extractingPath("$.detail").isEqualTo("The access token is invalid or has expired.");
    }

    @Test
    void meWithTokenFromAnotherSecretIs401() {
        JwtProperties attacker = new JwtProperties(
                "a-completely-different-secret-0123456789", jwtProperties.issuer(), Duration.ofMinutes(60));
        String forged = new TokenService(JwtTestSupport.encoder(attacker), attacker).issue(UUID.randomUUID()).value();

        assertThat(me(forged)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void meWithExpiredTokenIs401() {
        Instant twoHoursAgo = Instant.now().minusSeconds(7200);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.issuer())
                .subject(UUID.randomUUID().toString())
                .issuedAt(twoHoursAgo)
                .expiresAt(twoHoursAgo.plusSeconds(3600))  // expired an hour ago (beyond the 60 s skew)
                .build();
        String expired = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        assertThat(me(expired))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader("WWW-Authenticate", "Bearer error=\"invalid_token\"");
    }

    @Test
    void validTokenForADeletedUserIs404() {
        // Signed by us, not expired, but no such row: tokens outlive users until exp.
        String token = new TokenService(encoder, jwtProperties).issue(UUID.randomUUID()).value();

        assertThat(me(token)).hasStatus(HttpStatus.NOT_FOUND);
    }
}
