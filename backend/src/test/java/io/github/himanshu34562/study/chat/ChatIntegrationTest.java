package io.github.himanshu34562.study.chat;

import static io.github.himanshu34562.study.ApiClient.json;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import io.github.himanshu34562.study.ApiClient;
import io.github.himanshu34562.study.TestcontainersConfiguration;
import io.github.himanshu34562.study.ingestion.SampleFiles;
import tools.jackson.databind.JsonNode;

/** Upload, ask, follow up, read back: the whole app with the fake AI, which always cites source 1. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ChatIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StringRedisTemplate redis;

    private ApiClient user;

    @BeforeEach
    void signUp() {
        user = new ApiClient(mvc);
    }

    @Test
    void anAnswerCitesThePageAndTheConversationCanBeReadBack() {
        UUID document = user.uploadReady("net.pdf", SampleFiles.pdf("udp is simple", "tcp handshake uses syn and ack"));

        JsonNode reply = json(user.post("/chat", "{\"question\": \"how does the tcp handshake work\"}"));

        assertThat(reply.get("answer").asString()).endsWith("[1]");
        JsonNode citation = reply.at("/citations/0");
        assertThat(citation.get("number").asInt()).isEqualTo(1);
        assertThat(citation.get("documentId").asString()).isEqualTo(document.toString());
        assertThat(citation.get("filename").asString()).isEqualTo("net.pdf");
        assertThat(citation.get("page").asInt()).isEqualTo(2);
        assertThat(citation.get("snippet").asString()).isEqualTo("tcp handshake uses syn and ack");

        String id = reply.get("conversationId").asString();
        JsonNode second = json(user.post("/chat", "{\"conversationId\": \"" + id + "\", \"question\": \"and udp?\"}"));
        assertThat(second.get("conversationId").asString()).isEqualTo(id);

        JsonNode messages = json(user.get("/conversations/" + id));
        assertThat(messages).extracting(m -> m.get("role").asString())
                .containsExactly("USER", "ASSISTANT", "USER", "ASSISTANT");
        assertThat(messages.get(1).get("citations")).isEqualTo(reply.get("citations"));
        assertThat(json(user.get("/conversations"))).singleElement()
                .satisfies(c -> assertThat(c.get("title").asString()).isEqualTo("how does the tcp handshake work"));
    }

    @Test
    void conversationsArePrivate() {
        user.uploadReady("a.pdf", SampleFiles.pdf("secret plan"));
        String id = json(user.post("/chat", "{\"question\": \"plan?\"}")).get("conversationId").asString();
        ApiClient stranger = new ApiClient(mvc);

        assertThat(stranger.get("/conversations/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(stranger.post("/chat", "{\"conversationId\": \"" + id + "\", \"question\": \"x\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(json(stranger.get("/conversations"))).isEmpty();
        assertThat(json(stranger.post("/chat", "{\"question\": \"secret plan\"}")).get("citations")).isEmpty();
    }

    @Test
    void theSameQuestionIsAnsweredFromTheCacheUntilTheLibraryChanges() {
        user.uploadReady("a.pdf", SampleFiles.pdf("tcp is reliable"));
        String question = "{\"question\": \"is tcp reliable\"}";
        JsonNode first = json(user.post("/chat", question));
        int cached = redis.keys("answer:*").size();

        JsonNode second = json(user.post("/chat", "{\"question\": \" Is TCP  reliable \"}"));
        assertThat(second.get("answer")).isEqualTo(first.get("answer"));  // quotes the first wording
        assertThat(second.get("conversationId")).isNotEqualTo(first.get("conversationId"));
        assertThat(redis.keys("answer:*")).hasSize(cached);

        user.uploadReady("b.pdf", SampleFiles.pdf("tcp again"));
        user.post("/chat", question);
        assertThat(redis.keys("answer:*")).hasSize(cached + 1);
    }

    @Test
    void askingTooOftenIs429WithRetryAfter() {
        for (int i = 0; i < 5; i++) {
            assertThat(user.post("/chat", "{\"question\": \"x\"}")).hasStatusOk();
        }
        MvcTestResult refused = user.post("/chat", "{\"question\": \"x\"}");
        assertThat(refused).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(Integer.parseInt(refused.getResponse().getHeader("Retry-After"))).isBetween(1, 6);
        assertThat(new ApiClient(mvc).post("/chat", "{\"question\": \"x\"}")).hasStatusOk();  // others can go on
    }

    @Test
    void badQuestionsAreRefused() {
        assertThat(user.post("/chat", "{\"question\": \"  \"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(user.post("/chat", "{\"question\": \"" + "x".repeat(2001) + "\"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(mvc.post().uri("/chat").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
