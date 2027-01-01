package io.github.himanshu34562.study.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

import io.github.himanshu34562.study.TestcontainersConfiguration;

/** UserRepository against the real (Testcontainers) Postgres. Every test is rolled back. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional  // on the class: applies to every test method
class UserRepositoryTest {

    @Autowired
    private UserRepository users;

    @Test
    void insertReturnsTheSavedRow() {
        User saved = users.insert("Asha@Example.com", "hash-1");

        assertThat(saved.id()).isNotNull();
        assertThat(saved.email()).isEqualTo("Asha@Example.com");  // stored as typed
        assertThat(saved.passwordHash()).isEqualTo("hash-1");
        assertThat(saved.createdAt()).isNotNull();
    }

    @Test
    void findByEmailIgnoresCase() {
        User saved = users.insert("Asha@Example.com", "hash-1");

        // Records compare field by field, so contains(saved) checks every column.
        assertThat(users.findByEmail("asha@EXAMPLE.com")).contains(saved);
    }

    @Test
    void findByEmailIsEmptyForUnknownEmail() {
        assertThat(users.findByEmail("nobody@example.com")).isEmpty();
    }

    @Test
    void insertRejectsDuplicateEmailInAnotherCase() {
        users.insert("Asha@Example.com", "hash-1");

        assertThatThrownBy(() -> users.insert("asha@example.com", "hash-2"))
                .isInstanceOf(DuplicateKeyException.class);
    }
}