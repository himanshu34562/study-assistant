package io.github.himanshu34562.study.auth;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * All SQL for the users table, hand-written with JdbcTemplate (decision D1: no ORM).
 * The rest of auth calls insert/findByEmail and never sees SQL.
 */
@Repository  // a bean that talks to the database; component scanning creates it
class UserRepository {
    // One column list for every query, so USER_ROW always finds the columns it reads.
    private static final String COLUMNS = "id, email, password_hash, created_at";

    // Called by JdbcTemplate once per result row: ResultSet row -> User.
    // Postgres timestamptz arrives as OffsetDateTime; we keep the moment as an Instant (UTC).
    private static final RowMapper<User> USER_ROW = (rs, rowNum) -> new User(
        rs.getObject("id", UUID.class),
        rs.getString("email"), 
        rs.getString("password_hash"), 
        rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    // Constructor injection: Spring passes its JdbcTemplate (backed by the HikariCP pool).
    UserRepository(JdbcTemplate jdbc){
        this.jdbc = jdbc;
    }

    /**
     * Saves a new user and returns the stored row; RETURNING gives back id (uuidv7()) and
     * created_at (now()) in the same round trip. No "exists?" check first: the unique index on
     * lower(email) rejects duplicates with DuplicateKeyException, even for simultaneous signups.
     */
    User insert(String email, String passwordHash) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash) VALUES (?, ?) RETURNING " + COLUMNS, USER_ROW, email, passwordHash);
    }

    /**
     * Case-insensitive lookup. lower(email) = lower(?) matches the V1 expression index, so
     * Postgres can use it. query() returns a List (empty if no row); the unique index allows
     * at most one row, so findFirst() turns it into an Optional.
     */
    Optional<User> findByEmail(String email) {
        return jdbc.query(
            "SELECT " + COLUMNS + " FROM users WHERE lower(email) = lower(?)",
                USER_ROW, email
        ).stream().findFirst();
    }

    /** Lookup by primary key (the token's sub claim). Empty if the user no longer exists. */
    Optional<User> findById(UUID id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM users WHERE id = ?", USER_ROW, id)
                .stream().findFirst();
    }
}
