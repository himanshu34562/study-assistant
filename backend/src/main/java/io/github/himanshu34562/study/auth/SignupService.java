package io.github.himanshu34562.study.auth;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Signup rules: clean the email, hash the password, and report a taken email in our own terms
 * (EmailTakenException) so the controller never sees SQL errors. Layers: controller -> service
 * -> repository.
 */
@Service  // a bean holding business rules; component scanning creates it
class SignupService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;  // the interface; BCrypt comes from PasswordConfig

    SignupService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    /** Creates the user. Throws EmailTakenException if the email exists in any letter case. */
    User signUp(String email, String rawPassword) {
        String cleanEmail = email.strip();                  // " a@b.com\n" -> "a@b.com"
        String hash = passwordEncoder.encode(rawPassword);  // salted BCrypt; the raw password stops here
        try {
            return users.insert(cleanEmail, hash);
        } catch (DuplicateKeyException e) {
            // The unique index said no. Translate the database error into a signup error.
            throw new EmailTakenException(cleanEmail, e);
        }
    }
    
}