package io.github.himanshu34562.study.documents;

import java.io.InputStream;
import java.nio.file.Path;

/**
 * Where document bytes live. An interface so local disk (now) can become object storage later
 * (S3-compatible) without touching DocumentService. Two steps so a failed upload leaves nothing:
 * stage() copies the bytes to a temp file and measures them; commit() moves it into place only
 * after the database row exists; discard() removes whatever is left.
 */
interface DocumentStorage {

    StagedFile stage(InputStream content);

    void commit(StagedFile staged, String storageKey);

    void discard(StagedFile staged);

    /** The bytes of a committed file. The caller closes the stream. */
    InputStream open(String storageKey);

    /** Removes a committed file; fine if it is already gone. */
    void delete(String storageKey);

    /** A received file waiting in temp storage, with what we learned while copying it. */
    record StagedFile(Path tempPath, long sizeBytes, String sha256, byte[] head) {}
}
