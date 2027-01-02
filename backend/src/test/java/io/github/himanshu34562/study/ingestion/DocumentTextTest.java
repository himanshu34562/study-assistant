package io.github.himanshu34562.study.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.github.himanshu34562.study.documents.DocumentProcessing;

class DocumentTextTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID DOCUMENT = UUID.randomUUID();

    private final DocumentProcessing documents = mock(DocumentProcessing.class);
    private final ChunkRepository chunks = mock(ChunkRepository.class);
    private final DocumentText texts = new DocumentText(documents, chunks);

    private static Chunk chunk(int index, int page, int start, String text) {
        return new Chunk(index, page, text, start, start + text.length());
    }

    @Test
    void overlappingChunksBecomeThePageAgain() {
        List<Passage> pages = DocumentText.join(DOCUMENT, "a.pdf", List.of(chunk(0, 1, 0, "one two"),
                chunk(1, 1, 4, "two three"), chunk(2, 1, 14, "four"), chunk(3, 3, 0, "page three")));

        assertThat(pages).extracting(Passage::page).containsExactly(1, 3);
        assertThat(pages).extracting(Passage::text).containsExactly("one two three\nfour", "page three");
    }

    // The real chunker, so the offsets are real too.
    @Test
    void joiningUndoesTheChunker() {
        String text = IntStream.range(0, 200).mapToObj(i -> "word" + i).reduce((a, b) -> a + " " + b).orElseThrow();
        List<Chunk> cut = new TextChunker(100, 20).chunkPages(List.of(new PageText(1, text)));
        assertThat(cut).hasSizeGreaterThan(5);

        assertThat(DocumentText.join(DOCUMENT, "a.pdf", cut).getFirst().text().replaceAll("\\s+", " ")).isEqualTo(text);
    }

    @Test
    void aSampleReachesFromTheFirstToTheLastChunk() {
        given(documents.readyDocuments(USER)).willReturn(Map.of(DOCUMENT, "a.pdf"));
        given(chunks.findAll(DOCUMENT)).willReturn(IntStream.range(0, 10).mapToObj(i -> chunk(i, i + 1, 0, "x")).toList());

        assertThat(texts.sample(USER, DOCUMENT, 4)).extracting(Passage::chunkIndex).containsExactly(0, 3, 6, 9);
        assertThat(texts.sample(USER, DOCUMENT, 1)).hasSize(1);
        assertThat(texts.sample(USER, DOCUMENT, 99)).hasSize(10);
        assertThat(texts.sample(UUID.randomUUID(), DOCUMENT, 4)).isEmpty();
        assertThat(texts.pages(UUID.randomUUID(), DOCUMENT)).isEmpty();
    }
}
