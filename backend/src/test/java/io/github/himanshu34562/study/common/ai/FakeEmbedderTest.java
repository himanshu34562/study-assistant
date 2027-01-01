package io.github.himanshu34562.study.common.ai;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for FakeEmbedder: determinism (every other test relies on it), vector size and
 * unit length, case/punctuation handling, the zero-vector branch, the "vector i belongs to
 * text i" contract, and the constructor guard.
 */
class FakeEmbedderTest {

    // Floats are rounded: compare with a tolerance, never with exact equality.
    private static final double TOLERANCE = 1e-6;

    // Safe as a field: JUnit creates a new test-class instance for every @Test.
    private final FakeEmbedder embedder = new FakeEmbedder();

    @Test
    void sameTextGivesSameVector() {
        // assertArrayEquals compares contents; assertEquals on arrays compares references.
        assertArrayEquals(embedder.embedOne("binary search tree"), embedder.embedOne("binary search tree"));
    }

    @Test
    void vectorsHaveConfiguredSizeAndUnitLength() {
        float[] vector = embedder.embedOne("TCP uses a three-way handshake");

        assertEquals(FakeEmbedder.DEFAULT_DIMENSIONS, vector.length);
        assertEquals(1.0, length(vector), TOLERANCE);
    }

    @Test
    void caseAndPunctuationAreIgnored() {
        assertArrayEquals(embedder.embedOne("hello world"), embedder.embedOne("Hello, WORLD!"));
    }

    @Test
    void textWithNoWordsGivesZeroVector() {
        float[] vector = embedder.embedOne("  ...!!! ");

        // new float[n] is all zeros, so it is the expected zero vector.
        assertArrayEquals(new float[FakeEmbedder.DEFAULT_DIMENSIONS], vector);
    }

    @Test
    void embedKeepsInputOrder() {
        List<float[]> vectors = embedder.embed(List.of("first text", "second text"));

        assertEquals(2, vectors.size());
        assertArrayEquals(embedder.embedOne("first text"), vectors.get(0));
        assertArrayEquals(embedder.embedOne("second text"), vectors.get(1));
    }

    @Test
    void modelNameIncludesSize() {
        FakeEmbedder small = new FakeEmbedder(16);

        assertEquals("fake-hash-16", small.modelName());
        assertEquals(16, small.dimensions());
        assertEquals(16, small.embedOne("any text").length);
    }

    @Test
    void rejectsBadDimensions() {
        assertThrows(IllegalArgumentException.class, () -> new FakeEmbedder(0));
    }

    // Euclidean length: sqrt of the sum of squares.
    private static double length(float[] vector) {
        double sumOfSquares = 0.0;
        for (float x : vector) {
            sumOfSquares += x * x;
        }
        return Math.sqrt(sumOfSquares);
    }
}
