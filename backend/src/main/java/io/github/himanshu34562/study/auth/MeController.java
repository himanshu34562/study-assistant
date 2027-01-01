package io.github.himanshu34562.study.auth;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * GET /me: who am I? The first locked endpoint. Spring Security has already checked the token
 * before this runs; the verified Jwt arrives as the principal and its sub is the user id.
 */
@RestController
class MeController {

    private final UserRepository users;

    MeController(UserRepository users) {
        this.users = users;
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        // A valid token can outlive its user (tokens can't be revoked before exp): answer 404.
        User user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User no longer exists."));
        return new MeResponse(user.id(), user.email(), user.createdAt());
    }

    /** JSON answer of GET /me. No passwordHash field. */
    record MeResponse(UUID id, String email, Instant createdAt) {}
}
