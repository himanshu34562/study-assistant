package io.github.himanshu34562.study.common.ai;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Deterministic, network-free EmbeddingProvider for tests, load tests and warmup 3.
 *
 * Uses the hashing trick: lowercase the text, split it into words, and for each word add 1
 * to vector[hash(word) mod dimensions]; then scale the vector to length 1. Texts that share
 * words get bumps in the same slots, so they point in similar directions and search gives
 * sensible (keyword-level) results. No meaning: "car" and "automobile" do not match.
 *
 * Deterministic across machines and runs because String.hashCode() is fixed by the Java spec.
 * Two different words can land in the same slot (a hash collision); with 768 slots and short
 * texts that is rare and only adds a little noise.
 */
public final class FakeEmbedder implements EmbeddingProvider {
    // Same vector size as our Gemini setting, so code sized for one works with the other.
    public static final int DEFAULT_DIMENSIONS = 768;

    private final int dimensions;
    private final Duration delay;  // per embed() call, like the network round trip of a real provider

    // Constructor chaining: Java has no default arguments, so the no-arg constructor
    // delegates to the one below (like a C++ delegating constructor).
    public FakeEmbedder() {
        this(DEFAULT_DIMENSIONS);
    }

    public FakeEmbedder(int dimensions) {
        this(dimensions, Duration.ZERO);
    }

    public FakeEmbedder(int dimensions, Duration delay) {
        if(dimensions <= 0) {
            throw new IllegalArgumentException("dimensions must be > 0, got " + dimensions);
        }
        this.dimensions = dimensions;
        this.delay = delay;
    }

    // @Override: the compiler checks this really matches an interface method,
    // so a misspelled name is a compile error instead of a silent extra method.
    @Override
    public List<float[]> embed(List<String> texts) {
        Objects.requireNonNull(texts , "texts must not be null");
        pause();
        // Pre-sized to the final count (like std::vector::reserve) to avoid regrowing.
        List<float[]> vectors = new ArrayList<>(texts.size());
        for(String text : texts) {
            vectors.add(embedText(text));
        }
        // Read-only list. The arrays inside are still mutable: callers must not change them.
        return List.copyOf(vectors);
    }

    @Override
    public int dimensions(){
        return dimensions;
    }

    // Includes the size: a 384-dim fake and a 768-dim fake are different "models"
    // whose vectors must not be mixed.
    @Override
    public String modelName() {
        return "fake-hash-" + dimensions;
    }

    // A question is never delayed: load tests measure our own search, not an imitated network.
    @Override
    public float[] embedQuery(String question) {
        return embedText(question);
    }

    private void pause() {
        if (delay.isZero()) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiException("Interrupted while waiting", true, null, e);
        }
    }

    // Embeds one text. A text with no letters or digits gives the zero vector.
    private float[] embedText(String text) {
        Objects.requireNonNull(text, "text must not be null");
        float[] vector = new float[dimensions]; // Java zero-fills new arrays (never garbage)
        // Locale.ROOT: same lowercasing on every machine (in Turkish, "I" lowercases to dotless "ı").
        // The regex splits on runs of anything that is not a letter (\p{L}) or digit (\p{N}),
        // in any alphabet; "\\p" in Java source is the regex \p.
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (word.isEmpty()) {
                continue;  // split gives a leading "" when text starts with punctuation
            }
            // hashCode can be negative; floorMod keeps the slot in [0, dimensions).
            // (Plain % would give a negative index for a negative hash, as in C++.)
            int slot = Math.floorMod(word.hashCode(), dimensions);
            vector[slot] += 1.0f;
        }
        normalize(vector);
        return vector;
    }

    // Scales the vector in place to length 1 (L2 norm), so cosine similarity
    // later becomes a plain dot product. 'static': uses no fields of the object.
    private static void normalize(float[] vector) {
        double sumOfSquares = 0.0; // double: less rounding error while summing 768 terms
        for (float x : vector) {
            sumOfSquares += x * x;
        }
        // No words at all: leave the zero vector (dividing by 0 would give NaN).
        // Search code must handle a zero vector.
        if (sumOfSquares == 0.0) {
            return;
        }
        float length = (float) Math.sqrt(sumOfSquares);
        for(int i = 0; i < vector.length; i++){
            vector[i] /=length;
        }
    }
}
