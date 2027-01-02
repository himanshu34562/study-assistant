package io.github.himanshu34562.study.documents;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.springframework.stereotype.Component;

/**
 * DocumentStorage on the local filesystem, under app.storage.dir:
 *   <dir>/.tmp/upload-*.part   while an upload is in flight
 *   <dir>/<ownerId>/<docId>    once committed (no client-chosen name ever reaches a path)
 * The temp folder sits inside dir so the final move is a rename on the same filesystem (atomic:
 * readers see no file or the whole file, never half of one).
 */
@Component
class LocalDiskStorage implements DocumentStorage {

    private final Path root;
    private final Path tempDir;

    LocalDiskStorage(StorageProperties properties) {
        this.root = properties.dir().toAbsolutePath().normalize();
        this.tempDir = root.resolve(".tmp");
    }

    @Override
    public StagedFile stage(InputStream content) {
        try {
            Files.createDirectories(tempDir);
            Path temp = Files.createTempFile(tempDir, "upload-", ".part");
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            long size;
            // DigestInputStream feeds every byte it passes on into the hash: one read computes
            // both the copy and the SHA-256, with no second pass over a 25 MB file.
            try (InputStream in = new DigestInputStream(content, sha256);
                    OutputStream out = Files.newOutputStream(temp)) {
                size = in.transferTo(out);
            }
            return new StagedFile(temp, size, HexFormat.of().formatHex(sha256.digest()), readHead(temp));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store the upload", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every JVM must provide SHA-256", e);
        }
    }

    @Override
    public void commit(StagedFile staged, String storageKey) {
        Path target = resolve(storageKey);
        try {
            Files.createDirectories(target.getParent());
            Files.move(staged.tempPath(), target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not move the upload into place", e);
        }
    }

    @Override
    public void discard(StagedFile staged) {
        try {
            Files.deleteIfExists(staged.tempPath());  // already gone after a successful commit
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete a temp upload", e);
        }
    }

    @Override
    public InputStream open(String storageKey) {
        try {
            return Files.newInputStream(resolve(storageKey));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not open a stored file", e);
        }
    }

    @Override
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolve(storageKey));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete a stored file", e);
        }
    }

    /** Absolute path for a key, refusing anything that would escape root (e.g. "../../etc"). */
    Path resolve(String storageKey) {
        Path path = root.resolve(storageKey).normalize();
        if (!path.startsWith(root) || path.equals(root)) {
            throw new IllegalArgumentException("Storage key escapes the storage folder: " + storageKey);
        }
        return path;
    }

    // First bytes of the file for type detection (fewer if the file is shorter).
    private static byte[] readHead(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return in.readNBytes(DocumentType.MAGIC_LENGTH);
        }
    }
}
