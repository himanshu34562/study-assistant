package io.github.himanshu34562.study.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;

/** Encoder + decoder as plain objects (no Spring): what they accept and what they refuse. */
class JwtConfigTest {

    private static final JwtProperties PROPERTIES = new JwtProperties(
            "test-only-secret-not-for-real-use-0123456789", "study-assistant", Duration.ofMinutes(60));

    private final JwtConfig config = new JwtConfig();
    private final JwtEncoder encoder = config.jwtEncoder(PROPERTIES);
    private final JwtDecoder decoder = config.jwtDecoder(PROPERTIES);

    // Signs a token for "user-123" with the given signer, issuer and times.
    private String token(JwtEncoder signer, String issuer, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject("user-123")
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return signer.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    @Test
    void tokenSurvivesTheRoundTrip() {
        Instant now = Instant.now();
        String token = token(encoder, "study-assistant", now, now.plusSeconds(3600));

        Jwt jwt = decoder.decode(token);

        assertThat(token.split("\\.")).hasSize(3);  // header.payload.signature
        assertThat(jwt.getSubject()).isEqualTo("user-123");
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtEncoder attacker = new JwtConfig().jwtEncoder(new JwtProperties(
                "a-completely-different-secret-0123456789", "study-assistant", Duration.ofMinutes(60)));
        Instant now = Instant.now();
        String forged = token(attacker, "study-assistant", now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(forged)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void editedPayloadIsRejected() {
        Instant now = Instant.now();
        String[] parts = token(encoder, "study-assistant", now, now.plusSeconds(3600)).split("\\.");
        // Swap the payload for one claiming to be someone else; keep the old signature.
        String evilPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"iss\":\"study-assistant\",\"sub\":\"someone-else\",\"exp\":9999999999}".getBytes());

        assertThatThrownBy(() -> decoder.decode(parts[0] + "." + evilPayload + "." + parts[2]))
                .isInstanceOf(BadJwtException.class);  // signature no longer matches
    }

    @Test
    void expiredTokenIsRejected() {
        Instant twoHoursAgo = Instant.now().minusSeconds(7200);
        String token = token(encoder, "study-assistant", twoHoursAgo, twoHoursAgo.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token))
                .isInstanceOf(JwtValidationException.class)  // signature fine, but too old
                .hasMessageContaining("expired");
    }

    @Test
    void wrongIssuerIsRejected() {
        Instant now = Instant.now();
        String token = token(encoder, "someone-else", now, now.plusSeconds(3600));

        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtValidationException.class);
    }
}
