package io.github.himanshu34562.study.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Login rules: look the user up, check the password with BCrypt, issue a token.
 * Unknown email and wrong password look identical from outside: same exception, same message,
 * and the same work (one BCrypt check), so even response time does not reveal which it was.
 */
@Service
class LoginService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;

    // A real BCrypt hash of a random value, made once at startup (about 120 ms). Checked when the
    // email is unknown, so that path also pays one full BCrypt comparison. Without it, "no such
    // user" would answer about 100 ms faster than "wrong password": a timing leak.
    private final String dummyHash;

    LoginService(UserRepository users, PasswordEncoder passwordEncoder, TokenService tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** Returns a token, or throws InvalidCredentialsException (never says which part was wrong). */
    TokenService.AccessToken login(String email, String rawPassword) {
        Optional<User> user = users.findByEmail(email.strip());  // same cleanup as signup
        String hash = user.map(User::passwordHash).orElse(dummyHash);
        boolean passwordMatches = passwordEncoder.matches(rawPassword, hash);  // always runs
        if (user.isEmpty() || !passwordMatches) {
            throw new InvalidCredentialsException();
        }
        return tokens.issue(user.get().id());
    }
}
