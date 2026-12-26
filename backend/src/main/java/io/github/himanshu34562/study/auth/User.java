package io.github.himanshu34562.study.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the users table (V1__create_users.sql), as an immutable value.
 * Package-private: only the auth module sees it; other modules get user ids, never this.
 * Never log it: the generated toString() prints every field, including passwordHash.
 */
record User(UUID id , String email , String passwordHash , Instant createdAt) {
}
