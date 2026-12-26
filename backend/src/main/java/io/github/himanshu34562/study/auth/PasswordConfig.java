package io.github.himanshu34562.study.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * One PasswordEncoder bean, shared by signup (1d) and login (1f) so both hash the same way.
 * Callers depend on the PasswordEncoder interface, so tests can use a cheaper strength.
 */
@Configuration(proxyBeanMethods = false)  // only creates beans; no @Bean method calls another
class PasswordConfig{
    // Strength 10 (the default): about 120 ms per hash on this laptop. Slow on purpose: it caps
    // how fast an attacker can test guesses against a leaked hash. Salt is random per hash and
    // stored inside the hash string ($2a$10$<22-char salt><hash>), so no salt column is needed.
    // BCrypt reads at most 72 bytes; Spring rejects longer passwords (validation catches it in 1d-3).
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}