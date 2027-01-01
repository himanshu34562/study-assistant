package io.github.himanshu34562.study.common.ai;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Embeddings from the Gemini REST API (batchEmbedContents): one HTTP call per embed(), several
 * texts per call. The key travels in a header, never in the URL, because URLs end up in logs.
 *
 * <p>gemini-embedding-2 has no "task type" field. Instead the text itself starts with a prefix
 * that says whether it is a stored document or a search query; the prefixes below come from
 * Google's embeddings guide. The model returns normalized vectors at 768 dimensions.
 *
 * <p>Free tier: Google may read what we send. Class notes only, nothing personal.
 */
final class GeminiEmbedder implements EmbeddingProvider {

    static final int DIMENSIONS = 768;  // must match chunks.embedding vector(768)

    private static final Pattern RETRY_DELAY = Pattern.compile("\"retryDelay\"\\s*:\\s*\"(\\d+)(?:\\.\\d+)?s\"");
    private static final Pattern PER_DAY = Pattern.compile("\"quotaId\"\\s*:\\s*\"[^\"]*PerDay", Pattern.CASE_INSENSITIVE);

    private final RestClient http;
    private final String model;
    private final Retrier retrier;

    GeminiEmbedder(EmbeddingProperties.Gemini settings, Retrier retrier) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(settings.timeout());  // without one, a silent server blocks us forever
        this.http = RestClient.builder()
                .baseUrl(settings.baseUrl())
                .requestFactory(requests)
                .defaultHeader("x-goog-api-key", settings.apiKey())
                .build();
        this.model = settings.model();
        this.retrier = retrier;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        return embedPrefixed(texts.stream().map(text -> "title: none | text: " + text).toList());
    }

    @Override
    public float[] embedQuery(String question) {
        return embedPrefixed(List.of("task: search result | query: " + question)).getFirst();
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    @Override
    public String modelName() {
        return model + "-" + DIMENSIONS;
    }

    private List<float[]> embedPrefixed(List<String> texts) {
        return texts.isEmpty() ? List.of() : retrier.call(() -> callOnce(texts));
    }

    private List<float[]> callOnce(List<String> texts) {
        String name = "models/" + model;
        Request body = new Request(texts.stream()
                .map(text -> new Item(name, new Content(List.of(new Part(text))), DIMENSIONS))
                .toList());
        Response response;
        try {
            response = http.post().uri("/v1beta/models/{model}:batchEmbedContents", model)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Response.class);
        } catch (RestClientResponseException e) {  // an answer, but 4xx or 5xx
            throw translate(e);
        } catch (ResourceAccessException e) {      // no answer: refused, reset or timed out
            throw new EmbeddingException("Gemini could not be reached", true, null, e);
        } catch (RestClientException e) {          // 200, but not the JSON we expect
            throw new EmbeddingException("Gemini sent an unreadable answer", false, null, e);
        }
        return vectors(response, texts.size());
    }

    // 429 = too many requests, 5xx = their problem: both worth another try, unless the quota for
    // the whole day is gone. Other 4xx (bad key, bad request) would fail the same way again.
    private static EmbeddingException translate(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        String body = e.getResponseBodyAsString(StandardCharsets.UTF_8);
        if (status == 429 && PER_DAY.matcher(body).find()) {
            return new EmbeddingException("Gemini daily quota used up (HTTP 429)", false, null, e);
        }
        Matcher delay = RETRY_DELAY.matcher(body);
        Duration asked = delay.find() ? Duration.ofSeconds(Long.parseLong(delay.group(1)) + 1) : null;
        return new EmbeddingException("Gemini answered HTTP " + status, status == 429 || status >= 500, asked, e);
    }

    // Trust nothing: a missing or short vector stored now would be a confusing search bug later.
    private static List<float[]> vectors(Response response, int expected) {
        List<Embedding> embeddings = response == null || response.embeddings() == null
                ? List.of() : response.embeddings();
        if (embeddings.size() != expected) {
            throw new EmbeddingException("Gemini returned " + embeddings.size() + " vectors for "
                    + expected + " texts", false, null, null);
        }
        List<float[]> vectors = new ArrayList<>(expected);
        for (Embedding embedding : embeddings) {
            if (embedding.values() == null || embedding.values().length != DIMENSIONS) {
                throw new EmbeddingException("Gemini returned a vector of the wrong size", false, null, null);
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
