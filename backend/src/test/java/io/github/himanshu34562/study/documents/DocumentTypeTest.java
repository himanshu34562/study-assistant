package io.github.himanshu34562.study.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** Type detection: the bytes decide, and the extension must agree. */
class DocumentTypeTest {

    static final byte[] PDF_HEAD = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
    static final byte[] ZIP_HEAD = {'P', 'K', 3, 4, 20, 0, 6, 0};
    static final byte[] OLE2_HEAD = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                                     (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};

    @Test
    void recognisesEachAcceptedType() {
        assertThat(DocumentType.detect(PDF_HEAD, "notes.pdf")).contains(DocumentType.PDF);
        assertThat(DocumentType.detect(ZIP_HEAD, "slides.pptx")).contains(DocumentType.PPTX);
        assertThat(DocumentType.detect(OLE2_HEAD, "old-slides.ppt")).contains(DocumentType.PPT);
    }

    @Test
    void extensionIsCaseInsensitive() {
        assertThat(DocumentType.detect(PDF_HEAD, "NOTES.PDF")).contains(DocumentType.PDF);
    }

    @Test
    void renamedFileIsRejected() {
        // An executable renamed to .pdf: the extension lies, the bytes don't.
        byte[] elf = {0x7F, 'E', 'L', 'F', 2, 1, 1, 0};
        assertThat(DocumentType.detect(elf, "totally-a.pdf")).isEmpty();
    }

    @Test
    void otherZipAndOle2FilesAreRejected() {
        assertThat(DocumentType.detect(ZIP_HEAD, "report.docx")).isEmpty();
        assertThat(DocumentType.detect(ZIP_HEAD, "archive.zip")).isEmpty();
        assertThat(DocumentType.detect(OLE2_HEAD, "letter.doc")).isEmpty();
    }

    @Test
    void pdfBytesWithAnotherExtensionAreRejected() {
        assertThat(DocumentType.detect(PDF_HEAD, "notes.pptx")).isEmpty();
    }

    @Test
    void tooShortFileIsRejected() {
        assertThat(DocumentType.detect(new byte[] {'%', 'P'}, "tiny.pdf")).isEmpty();
    }
}
