package io.github.himanshu34562.study.agent;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import io.github.himanshu34562.study.ApiClient;
import io.github.himanshu34562.study.TestcontainersConfiguration;
import io.github.himanshu34562.study.ingestion.SampleFiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The whole app without network: "/tool {...}" makes the fake model call that tool. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AgentIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private JdbcTemplate jdbc;

    private ApiClient user;

    @BeforeEach
    void signUp() {
        user = new ApiClient(mvc);
    }

    private JsonNode agent(String request) {
        redis.delete(redis.keys("bucket:user:*"));  // the user limit has its own test
        return json(user.post("/agent", new JsonMapper().writeValueAsString(java.util.Map.of("request", request))));
    }

    @Test
    void aQuizIsMadeTakenAndChecked() {
        user.uploadReady("net.pdf", SampleFiles.pdf("tcp resends lost packets"));

        JsonNode reply = agent("/make_quiz {\"document\": 1, \"questions\": 1}");

        String id = reply.at("/steps/0/quizId").asString();
        assertThat(reply.at("/steps/0/text").asString()).isEqualTo("Made a quiz with 1 questions: net.pdf");
        assertThat(json(user.get("/quizzes")).get(0).get("questions").asInt()).isEqualTo(1);

        JsonNode quiz = json(user.get("/quizzes/" + id));
        assertThat(quiz.at("/questions/0/options")).hasSize(4);
        assertThat(quiz.toString()).doesNotContain("correct", "explanation", "tcp resends");  // no peeking

        JsonNode blank = json(user.post("/quizzes/" + id + "/check", "{\"answers\": [null]}"));
        assertThat(blank.get("right").asInt()).isZero();
        int correct = blank.at("/questions/0/correct").asInt();
        assertThat(blank.at("/questions/0/snippet").asString()).isEqualTo("tcp resends lost packets");
        assertThat(json(user.post("/quizzes/" + id + "/check", "{\"answers\": [" + correct + "]}")).get("right").asInt()).isEqualTo(1);
        assertThat(user.post("/quizzes/" + id + "/check", "{\"answers\": []}")).hasStatus(HttpStatus.BAD_REQUEST);

        ApiClient stranger = new ApiClient(mvc);
        assertThat(stranger.get("/quizzes/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(stranger.post("/quizzes/" + id + "/check", "{\"answers\": [0]}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(stranger.delete("/quizzes/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(user.delete("/quizzes/" + id)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(json(user.get("/quizzes"))).isEmpty();
    }

    @Test
    void theRevisionListIsSharedByTheAgentAndTheButtons() {
        agent("/add_to_revision_list {\"topic\": \"TCP handshake\", \"note\": \"net.pdf, page 2\"}");
        assertThat(agent("/add_to_revision_list {\"topic\": \"tcp HANDSHAKE\"}").get("steps")).isEmpty();  // already there

        JsonNode item = json(user.get("/revision-items")).get(0);
        assertThat(item.get("topic").asString()).isEqualTo("TCP handshake");
        String uri = "/revision-items/" + item.get("id").asString();
        assertThat(user.post("/revision-items", "{\"topic\": \"TCP Handshake\"}")).hasStatus(HttpStatus.CONFLICT);
        assertThat(new ApiClient(mvc).patch(uri, "{\"done\": true}")).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(json(user.patch(uri, "{\"done\": true}")).get("done").asBoolean()).isTrue();
        assertThat(agent("/list_revision_items").get("answer").asString()).contains("The list is empty.");
        assertThat(user.post("/revision-items", "{\"topic\": \"TCP Handshake\"}")).hasStatus(HttpStatus.CREATED);
        assertThat(user.patch(uri, "{\"done\": false}")).hasStatus(HttpStatus.CONFLICT);  // open again elsewhere
        assertThat(json(user.get("/revision-items"))).extracting(i -> i.get("done").asBoolean()).containsExactly(false, true);

        assertThat(user.delete(uri)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(user.delete(uri)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(user.post("/revision-items", "{\"topic\": \" \"}")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aSummaryIsShownWithItsSourcesAndKept() {
        UUID document = user.uploadReady("net.pdf", SampleFiles.pdf("udp is simple", "tcp is reliable"));

        JsonNode first = agent("/summarize_document {\"document\": 1}");

        assertThat(first.get("answer").asString()).contains("Summary of net.pdf\nFake summary\n\n- point [1]");
        assertThat(first.at("/citations/0/page").asInt()).isEqualTo(1);
        jdbc.update("UPDATE summaries SET content = 'kept [2] [9]' WHERE document_id = ?", document);
        JsonNode second = agent("/summarize_document {\"document\": 1}");
        assertThat(second.get("answer").asString()).endsWith("net.pdf\nkept [1]");
        assertThat(second.at("/citations/0/page").asInt()).isEqualTo(2);

        assertThat(user.delete("/documents/" + document)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM summaries WHERE document_id = ?", Integer.class, document)).isZero();
    }

    @Test
    void agentAndChatShareConversations() {
        user.uploadReady("net.pdf", SampleFiles.pdf("tcp is reliable"));
        JsonNode reply = agent("/search_documents {\"query\": \"tcp\"}");
        assertThat(reply.at("/citations/0/filename").asString()).isEqualTo("net.pdf");

        String id = reply.get("conversationId").asString();
        user.post("/chat", "{\"conversationId\": \"" + id + "\", \"question\": \"and udp?\"}");
        assertThat(json(user.get("/conversations/" + id))).hasSize(4);
        assertThat(new ApiClient(mvc).post("/agent", "{\"conversationId\": \"" + id + "\", \"request\": \"x\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aRequestCountsDoubleForTheUserLimit() {
        assertThat(user.post("/agent", "{\"request\": \"hi\"}")).hasStatusOk();
        assertThat(user.post("/agent", "{\"request\": \"hi\"}")).hasStatusOk();
        assertThat(user.post("/agent", "{\"request\": \"hi\"}")).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(user.post("/agent", "{\"request\": \"\"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(mvc.post().uri("/agent").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
