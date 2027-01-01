package io.github.himanshu34562.study.warmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.himanshu34562.study.common.ai.EmbeddingProvider;
import io.github.himanshu34562.study.common.ai.FakeEmbedder;
import io.github.himanshu34562.study.ingestion.Chunk;

/**
 * Unit tests for InMemoryVectorStore: the cosine math on hand-checkable vectors, top-k edges,
 * ranking, and how the store uses its embedder (one batch call; a broken embedder is rejected).
 * The hand-written test doubles below show why EmbeddingProvider is an interface: the store
 * cannot tell them from a real embedder.
 */
class InMemoryVectorStoreTest {

    private static final double TOLERANCE = 1e-9;

    // --- cosine -----------------------------------------------------------

    @Test
    void cosineOfKnownVectors() {
        float[] x = {1, 0};
        float[] y = {0, 1};

        assertEquals(1.0, InMemoryVectorStore.cosine(x, x), TOLERANCE);   // same direction
        assertEquals(0.0, InMemoryVectorStore.cosine(x, y), TOLERANCE);   // perpendicular
        assertEquals(-1.0, InMemoryVectorStore.cosine(x, new float[] {-1, 0}), TOLERANCE); // opposite
        // {3,6} is {1,2} scaled by 3: same direction, so length does not matter.
        assertEquals(1.0, InMemoryVectorStore.cosine(new float[] {1, 2}, new float[] {3, 6}), TOLERANCE);
    }

    @Test
    void cosineWithZeroVectorIsZero() {
        assertEquals(0.0, InMemoryVectorStore.cosine(new float[] {0, 0}, new float[] {1, 1}));
    }

    @Test
    void cosineRejectsDifferentLengths() {
        assertThrows(IllegalArgumentException.class,
                () -> InMemoryVectorStore.cosine(new float[2], new float[3]));
    }

    // --- search -----------------------------------------------------------

    @Test
    void searchRanksMostSimilarChunkFirst() {
        InMemoryVectorStore store = new InMemoryVectorStore(new FakeEmbedder());
        store.addAll(List.of(
                chunk(0, "photosynthesis happens in leaves"),
                chunk(1, "tcp handshake uses syn and ack"),
                chunk(2, "binary search runs in log time")));

        List<InMemoryVectorStore.Hit> hits = store.search("tcp handshake", 3);

        assertEquals(3, hits.size());
        assertEquals(1, hits.get(0).chunk().index());
        // Scores never increase down the list.
        assertTrue(hits.get(0).score() > hits.get(1).score());
        assertTrue(hits.get(1).score() >= hits.get(2).score());
    }

    @Test
    void searchReturnsAtMostK() {
        InMemoryVectorStore store = new InMemoryVectorStore(new FakeEmbedder());
        store.addAll(List.of(chunk(0, "one"), chunk(1, "two"), chunk(2, "three")));

        assertEquals(2, store.search("one", 2).size());
        assertEquals(3, store.search("one", 10).size());  // fewer entries than k: return them all
    }

    @Test
    void emptyStoreGivesNoHits() {
        InMemoryVectorStore store = new InMemoryVectorStore(new FakeEmbedder());

        assertTrue(store.search("anything", 5).isEmpty());
    }

    @Test
    void rejectsBadK() {
        InMemoryVectorStore store = new InMemoryVectorStore(new FakeEmbedder());

        assertThrows(IllegalArgumentException.class, () -> store.search("query", 0));
    }

    // --- working with the embedder ----------------------------------------

    @Test
    void addAllEmbedsInOneBatch() {
        CountingEmbedder counting = new CountingEmbedder();
        InMemoryVectorStore store = new InMemoryVectorStore(counting);

        store.addAll(List.of(chunk(0, "a b"), chunk(1, "c d"), chunk(2, "e f")));

        assertEquals(1, counting.calls);  // three chunks, one embed() call
        assertEquals(3, store.size());
        assertEquals("fake-hash-768", store.modelName());
    }

    @Test
    void rejectsEmbedderThatReturnsWrongCount() {
        // Anonymous class: a one-off implementation defined right here.
        // (A lambda can't be used: the interface has three abstract methods, not one.)
        EmbeddingProvider broken = new EmbeddingProvider() {
            @Override
            public List<float[]> embed(List<String> texts) {
                return List.of();  // breaks the contract: zero vectors for one text
            }

            @Override
            public int dimensions() {
                return 2;
            }

            @Override
            public String modelName() {
                return "broken";
            }
        };
        InMemoryVectorStore store = new InMemoryVectorStore(broken);

        assertThrows(IllegalStateException.class, () -> store.addAll(List.of(chunk(0, "text"))));
        assertEquals(0, store.size());  // nothing half-stored
    }

    // --- helpers ----------------------------------------------------------

    // Offsets don't matter for search tests; they only need to be consistent with the text.
    private static Chunk chunk(int index, String text) {
        return new Chunk(index, text, 0, text.length());
    }

    // Test double: does the real work through a FakeEmbedder (delegation) and counts calls.
    private static final class CountingEmbedder implements EmbeddingProvider {
        private final FakeEmbedder delegate = new FakeEmbedder();
        int calls = 0;

        @Override
        public List<float[]> embed(List<String> texts) {
            calls++;
            return delegate.embed(texts);
        }

        @Override
        public int dimensions() {
            return delegate.dimensions();
        }

        @Override
        public String modelName() {
            return delegate.modelName();
        }
    }
}
