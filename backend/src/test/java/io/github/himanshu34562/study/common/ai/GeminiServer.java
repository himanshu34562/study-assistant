package io.github.himanshu34562.study.common.ai;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A small local server that plays Gemini: records each request and gives the next queued answer. */
final class GeminiServer {

    /** As the status: 200, but the connection ends in the middle of the body. */
    static final int BROKEN = -1;

    private record Answer(int status, String body) {}

    final List<JsonNode> requests = new ArrayList<>();
    final List<String> keysAndPaths = new ArrayList<>();
    private final Deque<Answer> answers = new ArrayDeque<>();
    private final HttpServer server;

    GeminiServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(new JsonMapper().readTree(exchange.getRequestBody().readAllBytes()));
            keysAndPaths.add(exchange.getRequestHeaders().getFirst("x-goog-api-key") + " " + exchange.getRequestURI());
            Answer answer = answers.remove();
            byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
            if (answer.status() == BROKEN) {  // promise more bytes than we send, then hang up
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length + 100);
                exchange.getResponseBody().write(body);
                exchange.getResponseBody().flush();
                exchange.close();
                return;
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(answer.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    void answer(int status, String body) {
        answers.add(new Answer(status, body));
    }

    GeminiClient client() {
        return new GeminiClient(new GeminiProperties("test-key", "http://localhost:" + server.getAddress().getPort()),
                Duration.ofSeconds(5));
    }

    void stop() {
        server.stop(0);
    }
}
