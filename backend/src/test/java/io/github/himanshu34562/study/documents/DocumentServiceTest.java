package io.github.himanshu34562.study.documents;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The pure helper; the upload steps themselves are covered end to end in DocumentsIntegrationTest. */
class DocumentServiceTest {

    @Test
    void keepsOnlyTheLastPathSegment() {
        assertThat(DocumentService.cleanFilename("C:\\Users\\me\\notes.pdf")).isEqualTo("notes.pdf");
        assertThat(DocumentService.cleanFilename("/home/me/../../etc/notes.pdf")).isEqualTo("notes.pdf");
    }

    @Test
    void dropsControlCharactersAndSpaces() {
        assertThat(DocumentService.cleanFilename("  evil\r\nname.pdf ")).isEqualTo("evilname.pdf");
    }

    @Test
    void missingNameBecomesDocument() {
        assertThat(DocumentService.cleanFilename(null)).isEqualTo("document");
        assertThat(DocumentService.cleanFilename("folder/")).isEqualTo("document");
    }

    @Test
    void longNamesKeepTheirEndSoTheExtensionSurvives() {
        String cleaned = DocumentService.cleanFilename("a".repeat(300) + ".pdf");
        assertThat(cleaned).hasSize(DocumentService.MAX_FILENAME_LENGTH).endsWith(".pdf");
    }
}
