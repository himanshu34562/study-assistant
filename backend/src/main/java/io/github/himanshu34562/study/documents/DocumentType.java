package io.github.himanshu34562.study.documents;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The file types we accept (decision D4), recognised by their first bytes ("magic numbers"),
 * not by the Content-Type the client sends, which is just a claim anyone can fake.
 * The extension must agree too: PPTX is a ZIP (so is .docx or any .zip), and PPT is an OLE2
 * container (so is .doc), so the magic alone can't tell them apart.
 */
enum DocumentType {

    PDF("application/pdf", ".pdf", new byte[] {'%', 'P', 'D', 'F', '-'}),
    PPTX("application/vnd.openxmlformats-officedocument.presentationml.presentation", ".pptx",
            new byte[] {'P', 'K', 3, 4}),                                        // ZIP local file header
    PPT("application/vnd.ms-powerpoint", ".ppt",
            new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                        (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1});            // OLE2 compound file

    /** Longest magic; read at least this many bytes of a file before calling detect. */
    static final int MAGIC_LENGTH = 8;

    private final String mimeType;
    private final String extension;
    private final byte[] magic;

    DocumentType(String mimeType, String extension, byte[] magic) {
        this.mimeType = mimeType;
        this.extension = extension;
        this.magic = magic;
    }

    String mimeType() {
        return mimeType;
    }

    /** The type whose magic starts the file AND whose extension ends the name, if any. */
    static Optional<DocumentType> detect(byte[] head, String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> lower.endsWith(type.extension) && type.startsWithMagic(head))
                .findFirst();
    }

    private boolean startsWithMagic(byte[] head) {
        return head.length >= magic.length
                && Arrays.equals(head, 0, magic.length, magic, 0, magic.length);
    }
}
