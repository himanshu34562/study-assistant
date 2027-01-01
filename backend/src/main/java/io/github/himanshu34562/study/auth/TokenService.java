package io.github.himanshu34562.study.auth;

import java.time.Instant;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import io.github.himanshu34562.study.common.JwtProperties;

/**
 * Issues access tokens. The payload is readable by anyone holding the token (base64url, not
 * encrypted), so it carries only the user id, never an email or anything secret.
 */
@Service
class TokenService {

    private final JwtEncoder encoder;
    private final JwtProperties properties;

    TokenService(JwtEncoder encoder, JwtProperties properties) {
        this.encoder = encoder;
        this.properties = properties;
    }

    /** A signed HS256 token: iss = our issuer, sub = the user id, valid for app.jwt.ttl. */
    AccessToken issue(UUID userId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(userId.toString())           // "who": the only identity claim we need
                .issuedAt(now)
                .expiresAt(now.plus(properties.ttl()))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();  // must match the decoder
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(value, properties.ttl().toSeconds());
    }

    /** The token string and how many seconds it stays valid. */
    record AccessToken(String value, long expiresInSeconds) {}
}
