package io.github.himanshu34562.study.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

/** LocalDiskStorage in a throwaway folder JUnit creates and deletes for each test. */
class LocalDiskStorageTest {

    @TempDir
    Path dir;

    private LocalDiskStorage storage;

    @BeforeEach
    void setUp() {
        storage = new LocalDiskStorage(new StorageProperties(dir, DataSize.ofMegabytes(25)));
    }

    private DocumentStorage.StagedFile stage(String content) {
        return storage.stage(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void stageMeasuresAndHashesWhileCopying() {
        DocumentStorage.StagedFile staged = stage("abc");

        assertThat(staged.sizeBytes()).isEqualTo(3);
        // The well-known SHA-256 of "abc" (FIPS 180-2 test vector).
        assertThat(staged.sha256())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(staged.head()).containsExactly('a', 'b', 'c');
        assertThat(staged.tempPath()).exists().startsWith(dir.resolve(".tmp"));
    }

    @Test
    void commitMovesTheFileUnderItsKey() throws Exception {
        DocumentStorage.StagedFile staged = stage("%PDF-1.7 hello");

        storage.commit(staged, "owner-1/doc-1");

        assertThat(dir.resolve("owner-1/doc-1")).hasContent("%PDF-1.7 hello");
        assertThat(staged.tempPath()).doesNotExist();
        storage.discard(staged);  // safe after commit: nothing left to delete
    }

    @Test
    void discardDeletesAnUncommittedUpload() {
        DocumentStorage.StagedFile staged = stage("rejected");

        storage.discard(staged);

        assertThat(staged.tempPath()).doesNotExist();
    }

    @Test
    void keysCannotEscapeTheStorageFolder() {
        assertThatThrownBy(() -> storage.resolve("../outside")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.resolve("owner/../../etc/passwd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.resolve("/etc/passwd")).isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.isDirectory(dir)).isTrue();
    }
}
