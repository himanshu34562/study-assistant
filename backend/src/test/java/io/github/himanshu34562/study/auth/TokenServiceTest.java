package io.github.himanshu34562.study.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import io.github.himanshu34562.study.common.JwtProperties;
import io.github.himanshu34562.study.common.JwtTestSupport;

/** TokenService with the real encoder; the real decoder checks what it produced. */
class TokenServiceTest {

    private static final JwtProperties PROPERTIES = new JwtProperties(
            "test-only-secret-not-for-real-use-0123456789", "study-assistant", Duration.ofMinutes(60));

    private final TokenService tokens = new TokenService(JwtTestSupport.encoder(PROPERTIES), PROPERTIES);
    private final JwtDecoder decoder = JwtTestSupport.decoder(PROPERTIES);

    @Test
    void tokenCarriesTheUserIdIssuerAndLifetime() {
        UUID userId = UUID.fromString("01a2b24b-6f0e-78f2-816c-d035f8d2cfca");

        TokenService.AccessToken token = tokens.issue(userId);
        Jwt jwt = decoder.decode(token.value());  // throws if the signature or claims were wrong

        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        // getIssuer() would try to parse "iss" as a URL; ours is a plain name, so read the string.
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("study-assistant");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(60));
        assertThat(token.expiresInSeconds()).isEqualTo(3600);
    }

    @Test
    void payloadHoldsNoEmailOrPassword() {
        Jwt jwt = decoder.decode(tokens.issue(UUID.randomUUID()).value());

        // Anyone holding the token can read its payload: only these standard claims may be in it.
        assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("iss", "sub", "iat", "exp");
    }
}
