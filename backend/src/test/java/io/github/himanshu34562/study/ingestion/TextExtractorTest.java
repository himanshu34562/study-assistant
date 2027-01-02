package io.github.himanshu34562.study.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Real files through the real Tika parsers, no Spring. */
class TextExtractorTest {

    private static final String PDF = "application/pdf";
    private static final String PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation";
    private static final String PPT = "application/vnd.ms-powerpoint";

    @Test
    void pdfPagesKeepTheirNumbersEvenWhenOneIsBlank() throws Exception {
        List<PageText> pages = extract(SampleFiles.pdf("TCP handshake\nSYN then ACK", "", "UDP"), PDF);

        assertThat(pages).containsExactly(
                new PageText(1, "TCP handshake\nSYN then ACK"), new PageText(2, ""), new PageText(3, "UDP"));
    }

    @Test
    void pptxSlidesWithoutTemplateTextOrNotes() throws Exception {
        assertThat(extract(SampleFiles.pptx("first body", "second body"), PPTX)).containsExactly(
                new PageText(1, "Title\nfirst body"), new PageText(2, "Title\nsecond body"));
    }

    @Test
    void oldPptSlides() throws Exception {
        assertThat(extract(SampleFiles.ppt("first body", "second body"), PPT)).containsExactly(
                new PageText(1, "first body"), new PageText(2, "second body"));
    }

    @Test
    void damagedAndProtectedFilesGiveAMessageForTheUser() {
        assertThatThrownBy(() -> extract("%PDF-1.7 rubbish".getBytes(), PDF))
                .isInstanceOf(IngestionException.class).hasMessageContaining("may be damaged");
        assertThatThrownBy(() -> extract(new byte[] {'P', 'K', 3, 4, 0, 0}, PPTX))
                .isInstanceOf(IngestionException.class).hasMessageContaining("may be damaged");
        assertThatThrownBy(() -> extract(SampleFiles.encryptedPdf("secret"), PDF))
                .isInstanceOf(IngestionException.class).hasMessageContaining("password protected");
    }

    @Test
    void tooMuchTextStopsTheParser() {
        TextExtractor small = extractor(20, Duration.ofSeconds(30));

        assertThatThrownBy(() -> small.extract(
                () -> new ByteArrayInputStream(SampleFiles.pdf("more than twenty characters here")), PDF))
                .isInstanceOf(IngestionException.class).hasMessageContaining("too much text (limit: 20");
    }

    @Test
    void aStuckFileTimesOut() {
        InputStream stuck = new InputStream() {
            @Override
            public int read() {
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return -1;
            }
        };

        assertThatThrownBy(() -> extractor(1000, Duration.ofMillis(200)).extract(() -> stuck, PDF))
                .isInstanceOf(IngestionException.class).hasMessageContaining("took too long");
    }

    @Test
    void cleanRemovesWhatPostgresCannotStoreAndExtraSpace() {
        assertThat(PageCollector.clean(" a\u0000b \u00A0 c \n\n  \n d\t\te ")).isEqualTo("ab c\nd e");
    }

    private static List<PageText> extract(byte[] file, String type) throws Exception {
        return extractor(100_000, Duration.ofSeconds(60)).extract(() -> new ByteArrayInputStream(file), type);
    }

    private static TextExtractor extractor(int maxChars, Duration timeout) {
        return new TextExtractor(new IngestionProperties(1200, 200, maxChars, timeout, 20, 1, true, 3,
                Duration.ofSeconds(10), Duration.ofSeconds(30), Duration.ofHours(1)));
    }
}
