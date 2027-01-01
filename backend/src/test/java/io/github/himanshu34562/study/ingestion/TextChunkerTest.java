package io.github.himanshu34562.study.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for TextChunker: one exact example, the edge cases (text that fits exactly,
 * empty text), rules that must hold on a longer text, and the guards (bad settings, null,
 * read-only result). JUnit creates a fresh instance of this class for every @Test method,
 * so tests cannot share state. Each test follows arrange / act / assert, split by blank lines.
 */
class TextChunkerTest {

    // static final = a class-wide constant (like static const in C++).
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz";

    @Test
    void splitsWithOverlap() {
        List<Chunk> chunks = new TextChunker(10, 3).chunk(ALPHABET);

        // Record equals compares values, so whole lists can be compared in one assert.
        List<Chunk> expected = List.of(
                new Chunk(0, "abcdefghij", 0, 10),
                new Chunk(1, "hijklmnopq", 7, 17),
                new Chunk(2, "opqrstuvwx", 14, 24),
                new Chunk(3, "vwxyz", 21, 26));
        assertEquals(expected, chunks);
    }

    @Test
    void textThatFitsExactlyGivesOneChunk() {
        List<Chunk> chunks = new TextChunker(10, 3).chunk("0123456789");

        // Without the 'break' there would be a second chunk "789" made only of overlap.
        assertEquals(List.of(new Chunk(0, "0123456789", 0, 10)), chunks);
    }

    @Test
    void emptyTextGivesNoChunks() {
        assertTrue(new TextChunker(10, 3).chunk("").isEmpty());
    }

    @Test
    void chunksMatchSourceAndCoverIt() {
        String text = "The quick brown fox jumps over the lazy dog. ".repeat(20);
        int size = 50;
        int overlap = 12;

        List<Chunk> chunks = new TextChunker(size, overlap).chunk(text);

        // Coverage: first chunk starts at 0, last one ends at the end of the text.
        assertEquals(0, chunks.get(0).start());
        assertEquals(text.length(), chunks.get(chunks.size() - 1).end());
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            assertEquals(i, c.index());
            assertEquals(text.substring(c.start(), c.end()), c.text());
            assertTrue(c.length() <= size, "chunk " + i + " is too long");
            if (i > 0) {
                Chunk previous = chunks.get(i - 1);
                assertTrue(c.start() > previous.start(), "no progress at chunk " + i);
                assertTrue(c.start() <= previous.end(), "text lost before chunk " + i);
                assertTrue(previous.end() - c.start() <= overlap, "too much overlap at chunk " + i);
            }
        }
    }

    @Test
    void cutsBetweenWords() {
        List<Chunk> chunks = new TextChunker(20, 8).chunk("alpha bravo charlie delta echo foxtrot");

        // Each chunk ends after a whole word and the overlap starts at a whole word.
        assertEquals(List.of("alpha bravo charlie", "charlie delta echo", "echo foxtrot"),
                chunks.stream().map(Chunk::text).toList());
    }

    @Test
    void neverCutsACharacterInHalf() {
        // An emoji is two Java chars (a surrogate pair); half of one can't be stored as UTF-8.
        for (Chunk c : new TextChunker(5, 2).chunk("\uD83D\uDE00".repeat(20))) {
            assertTrue(Character.isHighSurrogate(c.text().charAt(0)));
            assertTrue(Character.isLowSurrogate(c.text().charAt(c.length() - 1)));
        }
    }

    @Test
    void pagesKeepTheirNumberAndOneRunningIndex() {
        List<Chunk> chunks = new TextChunker(10, 3).chunkPages(List.of(
                new PageText(1, "0123456789abc"), new PageText(2, "  "), new PageText(3, "xyz")));

        assertEquals(List.of(0, 1, 2), chunks.stream().map(Chunk::index).toList());
        assertEquals(List.of(1, 1, 3), chunks.stream().map(Chunk::page).toList());  // blank page 2: no chunk
        assertEquals(0, chunks.get(2).start());  // offsets count from the start of each page
    }

    @Test
    void rejectsBadSettings() {
        // The lambda lets assertThrows run the code itself and catch the exception.
        assertThrows(IllegalArgumentException.class, () -> new TextChunker(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new TextChunker(10, -1));
        assertThrows(IllegalArgumentException.class, () -> new TextChunker(10, 10));
    }

    @Test
    void rejectsNullText() {
        TextChunker chunker = new TextChunker(10, 3);
        assertThrows(NullPointerException.class, () -> chunker.chunk(null));
    }

    @Test
    void returnedListIsReadOnly() {
        List<Chunk> chunks = new TextChunker(10, 3).chunk(ALPHABET);
        assertThrows(UnsupportedOperationException.class, () -> chunks.clear());
    }
}