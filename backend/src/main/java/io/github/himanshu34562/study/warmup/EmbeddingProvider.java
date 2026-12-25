package io.github.himanshu34562.study.warmup;

import java.util.List;

/**
 * The contract every embedder implements: FakeEmbedder (tests, load tests), later
 * GeminiEmbedder (main) and an optional Ollama fallback.
 *
 * Callers (search now; ingestion and chat later) depend only on this interface, so the
 * implementation can be swapped in one place, and tests run with no network or quota.
 * Like a C++ abstract class where every method is pure virtual; classes sign it with
 * 'implements EmbeddingProvider'. Interface methods are public automatically.
 *
 * Moves to the 'common' package in Phase 2 (see docs/DESIGN.md).
 */
public interface EmbeddingProvider {

    /**
     * Returns one vector per input text, in the same order.
     * Batched on purpose: one HTTP call for many texts saves free-tier requests per minute.
     * float[] (one packed block, like std::vector<float>) instead of List<Float>
     * (one boxed object per number) to save heap.
     * Convention: callers never modify a returned array (Java arrays are always mutable).
     */
    List<float[]> embed(List<String> texts);

    // Length of every vector this provider returns (768 for us). Lets callers reject
    // vectors of the wrong size before comparing them.
    int dimensions();

    // Stored next to every vector (embedding_model column later): vectors from different
    // models live in different spaces and must never be compared with each other.
    String modelName();

    // A 'default' method has a body: every implementation inherits it for free.
    // Convenience for a single text, written in terms of embed().
    default float[] embedOne(String text) {
        return embed(List.of(text)).get(0);
    }
}
