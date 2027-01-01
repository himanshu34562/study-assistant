package io.github.himanshu34562.study.auth;

/**
 * JSON answer of a successful login. The client sends accessToken back as
 * "Authorization: Bearer <accessToken>"; expiresIn (seconds) tells it when to log in again.
 */
record TokenResponse(String accessToken, String tokenType, long expiresIn) {

    static TokenResponse bearer(TokenService.AccessToken token) {
        return new TokenResponse(token.value(), "Bearer", token.expiresInSeconds());
    }
}
