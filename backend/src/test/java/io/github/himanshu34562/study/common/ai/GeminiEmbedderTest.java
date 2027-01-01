package io.github.himanshu34562.study.common.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * Our HTTP client against a small local server that plays Gemini: what we send, and how we react to
 * each kind of answer. It follows Google's documentation; only a run with a real key proves that the
 * real service agrees.
 */
class GeminiEmbedderTest {

    private final List<Duration> slept = new ArrayList<>();
    private GeminiServer server;
    private GeminiEmbedder embedder;

    @BeforeEach
    void startServer() throws IOException {
        server = new GeminiServer();
        embedder = new GeminiEmbedder(server.client(), "gemini-embedding-2",
                new Retrier(new RetrySettings(3, Duration.ofSeconds(2), Duration.ofSeconds(65)), slept::add),
                new Retrier(new RetrySettings(1, Duration.ofSeconds(1), Duration.ofSeconds(3)), slept::add));
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    @Test
    void sendsOneBatchAndReturnsVectorsInOrder() {
        server.answer(200, vectors(768, 0.25f, 0.5f));

        List<float[]> result = embedder.embed(List.of("first", "second"));

        assertThat(result).hasSize(2);
        assertThat(result.get(0)).hasSize(768).contains(0.25f);
        assertThat(result.get(1)).contains(0.5f);
        assertThat(server.keysAndPaths).containsExactly("test-key /v1beta/models/gemini-embedding-2:batchEmbedContents");
        JsonNode item = server.requests.getFirst().get("requests").get(1);
        assertThat(item.get("model").asString()).isEqualTo("models/gemini-embedding-2");
        assertThat(item.get("output_dimensionality").asInt()).isEqualTo(768);
        assertThat(item.get("content").get("parts").get(0).get("text").asString()).isEqualTo("title: none | text: second");
    }

    @Test
    void everyTextOfABatchCountsAgainstTheLimit() {
        server.answer(200, vectors(768, 1f, 2f));
        List<Integer> counted = new ArrayList<>();
        Retrier counting = new Retrier(new RetrySettings(1, Duration.ofSeconds(1), Duration.ofSeconds(1)), slept::add,
                requests -> { counted.add(requests); return Duration.ZERO; });

        new GeminiEmbedder(server.client(), "m", counting, counting).embed(List.of("a", "b"));

        assertThat(counted).containsExactly(2);
    }

    @Test
    void questionsGetTheQueryPrefix() {
        server.answer(200, vectors(768, 1f));

        embedder.embedQuery("what is TCP?");

        assertThat(server.requests.getFirst().get("requests").get(0).get("content").get("parts").get(0).get("text").asString())
                .isEqualTo("task: search result | query: what is TCP?");
    }

    @Test
    void rateLimitIsRetriedAfterTheDelayGoogleAsksFor() {
        server.answer(429, """
                {"error": {"code": 429, "details": [{"quotaId": "RequestsPerMinutePerProject"}, {"retryDelay": "17s"}]}}""");
        server.answer(503, "{}");
        server.answer(200, vectors(768, 1f));

        assertThat(embedder.embed(List.of("x"))).hasSize(1);

        assertThat(slept).hasSize(2);
        assertThat(slept.getFirst()).isEqualTo(Duration.ofSeconds(18));  // 17 s + 1 s of margin
    }

    @Test
    void dailyQuotaAndBadKeyAreNotRetried() {
        server.answer(429, """
                {"error": {"details": [{"quotaId": "EmbedContentRequestsPerDayPerProject"}, {"retryDelay": "9s"}]}}""");
        assertThatThrownBy(() -> embedder.embed(List.of("x"))).hasMessageContaining("daily quota");

        server.answer(403, "{}");
        assertThatThrownBy(() -> embedder.embed(List.of("x")))
                .hasMessageContaining("HTTP 403").hasMessageNotContaining("test-key");

        assertThat(slept).isEmpty();
    }

    @Test
    void wrongCountOrSizeIsAnErrorNotABadRow() {
        server.answer(200, vectors(768, 1f));
        assertThatThrownBy(() -> embedder.embed(List.of("a", "b"))).hasMessageContaining("1 vectors for 2 texts");

        server.answer(200, vectors(3072, 1f));
        assertThatThrownBy(() -> embedder.embed(List.of("a"))).hasMessageContaining("wrong size");
    }

    @Test
    void unreachableServerIsRetriedThenReported() {
        server.stop();

        assertThatThrownBy(() -> embedder.embed(List.of("x")))
                .isInstanceOf(AiException.class).hasMessageContaining("could not be reached");
        assertThat(slept).hasSize(2);  // 3 attempts
    }

    @Test
    void settingsNeverPrintTheKey() {
        assertThat(new GeminiProperties("test-key", "u").toString())
                .doesNotContain("test-key");
    }

    // One vector per value, every component equal to it.
    private static String vectors(int size, float... values) {
        List<String> parts = new ArrayList<>();
        for (float value : values) {
            float[] vector = new float[size];
            Arrays.fill(vector, value);
            parts.add("{\"values\": " + Arrays.toString(vector) + "}");
        }
        return "{\"embeddings\": [" + String.join(",", parts) + "]}";
    }
}
