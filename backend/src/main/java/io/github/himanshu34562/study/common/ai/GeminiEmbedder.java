package io.github.himanshu34562.study.common.ai;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Embeddings from Gemini (batchEmbedContents): one HTTP call per embed(), several texts per call.
 * A batch saves round trips but no quota: Google counts every text as a request (P3-03).
 *
 * <p>gemini-embedding-2 has no "task type" field. Instead the text itself starts with a prefix
 * that says whether it is a stored document or a search query; the prefixes below come from
 * Google's embeddings guide. The model returns normalized vectors at 768 dimensions.
 */
final class GeminiEmbedder implements EmbeddingProvider {

    static final int DIMENSIONS = 768;  // must match chunks.embedding vector(768)

    private final GeminiClient gemini;
    private final String model;
    private final Retrier retrier;
    private final Retrier queryRetrier;

    GeminiEmbedder(GeminiClient gemini, String model, Retrier retrier, Retrier queryRetrier) {
        this.gemini = gemini;
        this.model = model;
        this.retrier = retrier;
        this.queryRetrier = queryRetrier;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        return embedPrefixed(texts.stream().map(text -> "title: none | text: " + text).toList(), retrier);
    }

    @Override
    public float[] embedQuery(String question) {
        return embedPrefixed(List.of("task: search result | query: " + question), queryRetrier).getFirst();
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    @Override
    public String modelName() {
        return model + "-" + DIMENSIONS;
    }

    private List<float[]> embedPrefixed(List<String> texts, Retrier patience) {
        return texts.isEmpty() ? List.of() : patience.call(texts.size(), () -> callOnce(texts));
    }

    private List<float[]> callOnce(List<String> texts) {
        String name = "models/" + model;
        Request body = new Request(texts.stream()
                .map(text -> new Item(name, new Content(List.of(new Part(text))), DIMENSIONS))
                .toList());
        return vectors(gemini.call(model, "batchEmbedContents", body, Response.class), texts.size());
    }

    // Trust nothing: a missing or short vector stored now would be a confusing search bug later.
    private static List<float[]> vectors(Response response, int expected) {
        List<Embedding> embeddings = response == null || response.embeddings() == null
                ? List.of() : response.embeddings();
        if (embeddings.size() != expected) {
            throw new AiException("Gemini returned " + embeddings.size() + " vectors for "
                    + expected + " texts", false, null, null);
        }
        List<float[]> vectors = new ArrayList<>(expected);
        for (Embedding embedding : embeddings) {
            if (embedding.values() == null || embedding.values().length != DIMENSIONS) {
                throw new AiException("Gemini returned a vector of the wrong size", false, null, null);
            }
            vectors.add(embedding.values());
        }
        return vectors;
    }

    // The JSON shapes of batchEmbedContents.
    record Request(List<Item> requests) {}
    record Item(String model, Content content, @JsonProperty("output_dimensionality") int outputDimensionality) {}
    record Content(List<Part> parts) {}
    record Part(String text) {}
    record Response(List<Embedding> embeddings) {}
    record Embedding(float[] values) {}
}
