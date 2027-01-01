package io.github.himanshu34562.study.warmup;


import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import io.github.himanshu34562.study.common.ai.EmbeddingProvider;
import io.github.himanshu34562.study.ingestion.Chunk;



/**
 * A tiny in-memory vector store: holds chunks with their vectors and returns the k chunks
 * most similar to a query by cosine similarity. A small version of what pgvector does in Phase 2.
 *
 * One EmbeddingProvider per store, passed in through the constructor (constructor injection),
 * so chunks and queries are always embedded by the same model, and tests can pass a fake.
 *
 * Search is brute force: score every entry, sort, take k. O(n log n), fine for hundreds of
 * chunks. Possible extension: a size-k min-heap (PriorityQueue) for O(n log k).
 * Not thread-safe: the ArrayList must not be written from several threads at once.
 */
public final class InMemoryVectorStore {
    // A search result handed to callers. Nested records are implicitly static
    // (not tied to a store instance); compiled to InMemoryVectorStore$Hit.class.
    public record Hit(Chunk chunk , double score) {}

    // Internal row, hidden from callers. The vector is never modified after it is stored.
    private record Entry(Chunk chunk , float[] vector) {}

    private final EmbeddingProvider embedder;

    private final List<Entry> entries = new ArrayList<>();

    // requireNonNull returns its argument, so check and assign happen in one line.
    public InMemoryVectorStore(EmbeddingProvider embedder) {
        this.embedder = Objects.requireNonNull(embedder , "embedder must not be null");
    }

    // Embeds all chunks in ONE batched call (saves free-tier requests with a real provider),
    // then stores each chunk with its vector. Calling it again appends more chunks.
    public void addAll(List<Chunk> chunks){
        Objects.requireNonNull(chunks , "chunks must not be null");
        // Stream pipeline: each Chunk -> its text. Chunk::text is short for c -> c.text().
        List<String> texts = chunks.stream().map(Chunk::text).toList();
        List<float[]> vectors = embedder.embed(texts);
        // IllegalStateException (not ...Argument): the caller did nothing wrong; the embedder broke
        // its contract of one vector per text. Checked before storing anything, so a broken
        // embedder cannot leave the store half-filled.
        if(vectors.size() != chunks.size()) {
            throw new IllegalStateException("embedder returned " + vectors.size() + " vectors for " + chunks.size() + " texts");
        }
        for(int i = 0; i < chunks.size(); ++i) {
            entries.add(new Entry(chunks.get(i), vectors.get(i)));
        }
    }

    public int size() {
        return entries.size();
    }

    // The model behind every stored vector; later saved as the embedding_model column.
    public String modelName() {
        return embedder.modelName();
    }

    /**
     * Returns up to k hits, highest score first. Fewer than k if the store holds fewer
     * entries; empty if the store is empty. Ties keep insertion order (sorted() is stable).
     */
    public List<Hit> search(String query, int k) {
        Objects.requireNonNull(query, "query must not be null");
        if(k <= 0) {
            throw new IllegalArgumentException("k must be > 0, got " + k);
        }
        // Same embedder as the stored chunks, so query and chunk vectors are comparable.
        float[] queryVector = embedder.embedOne(query);
        // Pipeline: score every entry -> sort by score, highest first
        // (comparingDouble builds an ascending comparator; reversed() flips it) -> keep k -> list.
        return entries.stream().map(e -> new Hit(e.chunk(), cosine(queryVector, e.vector()))).sorted(Comparator.comparingDouble(Hit :: score).reversed()).limit(k).toList();
    }

    /**
     * Cosine similarity: dot(a, b) / (|a| * |b|), the cosine of the angle between the vectors.
     * 1 = same direction, 0 = unrelated, -1 = opposite. Ignores length, so long chunks are not
     * favoured. Computes the full formula rather than assuming unit-length input, because not
     * every provider returns normalized vectors.
     * Package-private (no modifier) so tests in the same package can call it directly.
     */
    static double cosine(float[] a, float[] b) {
        // Vectors of different sizes come from different models or a bug: never compare them.
        if(a.length != b.length) {
            throw new IllegalArgumentException("vector lengths differ: " + a.length + " vs " + b.length);
        }
        // Accumulate in double: summing 768 float products in float loses precision.
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        // One pass computes the dot product and both squared lengths.
        for(int i =0; i<a.length; ++i){
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        // A zero vector (e.g. empty query) has no direction; return 0 instead of NaN from 0/0.
        if (normA == 0.0 || normB == 0.0){
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

}
