package io.github.himanshu34562.study.common;

import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

/**
 * Test-only door to JwtConfig's package-private bean methods, so tests in other modules (auth)
 * build exactly the encoder and decoder the app uses, without starting Spring.
 */
public final class JwtTestSupport {

    private JwtTestSupport() {}  // static helpers only

    public static JwtEncoder encoder(JwtProperties properties) {
        return new JwtConfig().jwtEncoder(properties);
    }

    public static JwtDecoder decoder(JwtProperties properties) {
        return new JwtConfig().jwtDecoder(properties);
    }
}
