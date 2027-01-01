package io.github.himanshu34562.study.common.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Our HTTP client against a small local server that plays Gemini: what we send, and how we react to
 * each kind of answer. It follows Google's documentation; only a run with a real key proves that the
 * real service agrees.
 */
class GeminiEmbedderTest {

    private static final JsonMapper JSON = new JsonMapper();

    private record Answer(int status, String body) {}

    private final Deque<Answer> answers = new ArrayDeque<>();
    private final List<JsonNode> requests = new ArrayList<>();
    private final List<String> keysAndPaths = new ArrayList<>();
    private final List<Duration> slept = new ArrayList<>();
    private HttpServer server;
    private GeminiEmbedder embedder;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(JSON.readTree(exchange.getRequestBody().readAllBytes()));
            keysAndPaths.add(exchange.getRequestHeaders().getFirst("x-goog-api-key") + " " + exchange.getRequestURI());
            Answer answer = answers.remove();
            byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(answer.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        embedder = embedder("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private GeminiEmbedder embedder(String url) {
        return new GeminiEmbedder(
                new EmbeddingProperties.Gemini("test-key", url, "gemini-embedding-2", Duration.ofSeconds(5)),
                new Retrier(new EmbeddingProperties.Retry(3, Duration.ofSeconds(2), Duration.ofSeconds(65)), slept::add));
    }

    @Test
    void sendsOneBatchAndReturnsVectorsInOrder() {
        answers.add(vectors(768, 0.25f, 0.5f));

        List<float[]> result = embedder.embed(List.of("first", "second"));

        assertThat(result).hasSize(2);
        assertThat(result.get(0)).hasSize(768).contains(0.25f);
        assertThat(result.get(1)).contains(0.5f);
        assertThat(keysAndPaths).containsExactly("test-key /v1beta/models/gemini-embedding-2:batchEmbedContents");
        JsonNode item = requests.getFirst().get("requests").get(1);
        assertThat(item.get("model").asString()).isEqualTo("models/gemini-embedding-2");
        assertThat(item.get("output_dimensionality").asInt()).isEqualTo(768);
        assertThat(item.get("content").get("parts").get(0).get("text").asString()).isEqualTo("title: none | text: second");
    }

    @Test
    void questionsGetTheQueryPrefix() {
        answers.add(vectors(768, 1f));

        embedder.embedQuery("what is TCP?");

        assertThat(requests.getFirst().get("requests").get(0).get("content").get("parts").get(0).get("text").asString())
                .isEqualTo("task: search result | query: what is TCP?");
    }

    @Test
    void rateLimitIsRetriedAfterTheDelayGoogleAsksFor() {
        answers.add(new Answer(429, """
                {"error": {"code": 429, "details": [{"quotaId": "RequestsPerMinutePerProject"}, {"retryDelay": "17s"}]}}"""));
        answers.add(new Answer(503, "{}"));
        answers.add(vectors(768, 1f));

        assertThat(embedder.embed(List.of("x"))).hasSize(1);

        assertThat(slept).hasSize(2);
        assertThat(slept.getFirst()).isEqualTo(Duration.ofSeconds(18));  // 17 s + 1 s of margin
    }

    @Test
    void dailyQuotaAndBadKeyAreNotRetried() {
        answers.add(new Answer(429, """
                {"error": {"details": [{"quotaId": "EmbedContentRequestsPerDayPerProject"}, {"retryDelay": "9s"}]}}"""));
        assertThatThrownBy(() -> embedder.embed(List.of("x"))).hasMessageContaining("daily quota");

        answers.add(new Answer(403, "{}"));
        assertThatThrownBy(() -> embedder.embed(List.of("x")))
                .hasMessageContaining("HTTP 403").hasMessageNotContaining("test-key");

        assertThat(slept).isEmpty();
    }

    @Test
    void wrongCountOrSizeIsAnErrorNotABadRow() {
        answers.add(vectors(768, 1f));
        assertThatThrownBy(() -> embedder.embed(List.of("a", "b"))).hasMessageContaining("1 vectors for 2 texts");

        answers.add(vectors(3072, 1f));
        assertThatThrownBy(() -> embedder.embed(List.of("a"))).hasMessageContaining("wrong size");
    }

    @Test
    void unreachableServerIsRetriedThenReported() {
        int port = server.getAddress().getPort();
        server.stop(0);

        assertThatThrownBy(() -> embedder("http://localhost:" + port).embed(List.of("x")))
                .isInstanceOf(EmbeddingException.class).hasMessageContaining("could not be reached");
        assertThat(slept).hasSize(2);  // 3 attempts
    }

    @Test
    void settingsNeverPrintTheKey() {
        assertThat(new EmbeddingProperties.Gemini("test-key", "u", "m", Duration.ofSeconds(1)).toString())
                .doesNotContain("test-key");
    }

    // One vector per value, every component equal to it.
    private static Answer vectors(int size, float... values) {
        List<String> parts = new ArrayList<>();
        for (float value : values) {
            float[] vector = new float[size];
            Arrays.fill(vector, value);
            parts.add("{\"values\": " + Arrays.toString(vector) + "}");
        }
        return new Answer(200, "{\"embeddings\": [" + String.join(",", parts) + "]}");
    }
}
