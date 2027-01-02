package io.github.himanshu34562.study.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import io.github.himanshu34562.study.TestcontainersConfiguration;
import io.github.himanshu34562.study.documents.DocumentProcessing;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Upload to READY through the whole app, with a real RabbitMQ and the fake embedder. Not
 * @Transactional: the worker starts after the upload commits, and a test transaction never does.
 * Every test uses its own new users, so the rows left behind disturb nobody.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IngestionIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private ChunkSearch search;

    @Autowired
    private IngestionRelay relay;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private DocumentProcessing documents;

    @Autowired
    private JdbcTemplate jdbc;

    private String token;

    @BeforeEach
    void signIn() throws Exception {
        token = newUserToken();
    }

    @Test
    void aTwentyPagePdfBecomesReadyAndSearchableWithItsPageNumbers() throws Exception {
        String[] pages = new String[20];
        for (int i = 0; i < pages.length; i++) {
            pages[i] = "Lecture page " + (i + 1) + "\nfiller words about nothing in particular";
        }
        pages[13] = "photosynthesis converts sunlight into sugar";
        UUID id = upload("lecture.pdf", SampleFiles.pdf(pages));

        assertThat(awaitFinished(id).get("status").asString()).isEqualTo("READY");

        List<Passage> hits = search.search(me(), "how does photosynthesis use sunlight", 3);
        assertThat(hits.getFirst().page()).isEqualTo(14);
        assertThat(hits.getFirst().documentId()).isEqualTo(id);
        assertThat(hits.getFirst().filename()).isEqualTo("lecture.pdf");
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT page) FROM chunks WHERE document_id = ?",
                Integer.class, id)).isEqualTo(20);
    }

    @Test
    void slidesWorkTooAndStrangersFindNothing() throws Exception {
        UUID id = upload("slides.pptx", SampleFiles.pptx("tcp handshake"));
        assertThat(awaitFinished(id).get("status").asString()).isEqualTo("READY");
        assertThat(search.search(me(), "tcp handshake", 3)).hasSize(1);

        token = newUserToken();
        assertThat(search.search(me(), "tcp handshake", 3)).isEmpty();
    }

    @Test
    void searchEndpointChecksItsParametersAndTheToken() throws Exception {
        upload("dns.pdf", SampleFiles.pdf("dns turns names into addresses"));
        await().atMost(Duration.ofSeconds(30)).until(() -> search.search(me(), "dns", 1).size() == 1);

        JsonNode hits = body(get("/search?q=dns names&k=1"));
        assertThat(hits.get(0).get("text").asString()).isEqualTo("dns turns names into addresses");
        assertThat(hits.get(0).get("page").asInt()).isEqualTo(1);
        assertThat(get("/search?q= ")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get("/search?q=x&k=21")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(mvc.get().uri("/search?q=x").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    @Test
    void aDamagedFileFailsWithAReasonAndCanBeTriedAgain() throws Exception {
        UUID id = upload("broken.pdf", "%PDF-1.7 rubbish".getBytes());

        JsonNode failed = awaitFinished(id);
        assertThat(failed.get("status").asString()).isEqualTo("FAILED");
        assertThat(failed.get("failureReason").asString()).contains("may be damaged");

        assertThat(post("/documents/" + id + "/retry")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(awaitFinished(id).get("status").asString()).isEqualTo("FAILED");  // still damaged
    }

    @Test
    void onlyYourOwnFailedDocumentCanBeTriedAgain() throws Exception {
        UUID id = upload("ok.pdf", SampleFiles.pdf("fine"));
        awaitFinished(id);
        assertThat(post("/documents/" + id + "/retry")).hasStatus(HttpStatus.CONFLICT);

        token = newUserToken();
        assertThat(post("/documents/" + id + "/retry")).hasStatus(HttpStatus.NOT_FOUND);
    }

    // --- the queue: messages can be lost, late, repeated or hopeless ---

    @Test
    void anUploadWhoseMessageWasNeverSentIsFoundInTheDatabase() throws Exception {
        UUID id = upload("lost.pdf", SampleFiles.pdf("survives a lost message"));
        awaitFinished(id);
        // What the database looks like if the app died between the commit and sending.
        jdbc.update("UPDATE documents SET status = 'UPLOADED', queued_at = NULL WHERE id = ?", id);

        relay.wake();

        assertThat(awaitFinished(id).get("status").asString()).isEqualTo("READY");
        assertThat(jdbc.queryForObject("SELECT queued_at IS NOT NULL FROM documents WHERE id = ?",
                Boolean.class, id)).isTrue();
    }

    @Test
    void aMessageThatArrivesTwiceIsProcessedOnce() throws Exception {
        UUID id = upload("twice.pdf", SampleFiles.pdf("only once"));
        awaitFinished(id);

        rabbit.convertAndSend("", IngestionMessaging.QUEUE, new IngestDocument(id));
        rabbit.convertAndSend("", IngestionMessaging.QUEUE, new IngestDocument(id));
        UUID later = upload("later.pdf", SampleFiles.pdf("after the duplicates"));
        awaitFinished(later);  // one worker, in order: the duplicates have been handled

        assertThat(jdbc.queryForObject("SELECT attempt FROM documents WHERE id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE document_id = ?",
                Integer.class, id)).isEqualTo(1);
    }

    @Test
    void theNextWorkerTakesOverAndTheOldOneCanNoLongerFinish() throws Exception {
        UUID id = upload("takeover.pdf", SampleFiles.pdf("x"));
        awaitFinished(id);
        // queued_at stays set, so the relay doesn't interfere.
        jdbc.update("UPDATE documents SET status = 'UPLOADED' WHERE id = ?", id);

        DocumentProcessing.Claimed first = documents.claim(id, false).orElseThrow();
        assertThat(documents.claim(id, false)).isEmpty();  // a duplicate message changes nothing
        DocumentProcessing.Claimed second = documents.claim(id, true).orElseThrow();  // delivered again

        assertThat(documents.markFailed(first, "too late")).isFalse();
        assertThat(documents.markReady(second)).isTrue();
        assertThat(document(id).get("status").asString()).isEqualTo("READY");
    }

    @Test
    void aFailingTryIsRepeatedLaterAndAHopelessOneEndsInFailed() throws Exception {
        UUID id = upload("unlucky.pdf", SampleFiles.pdf("x"));
        awaitFinished(id);
        jdbc.update("DELETE FROM chunks WHERE document_id = ?", id);
        // A database error for this document only, for as long as the trigger exists.
        jdbc.execute("""
                CREATE OR REPLACE FUNCTION reject_chunk() RETURNS trigger LANGUAGE plpgsql AS
                $$ BEGIN RAISE EXCEPTION 'test: the disk is full'; END $$""");
        jdbc.execute("CREATE TRIGGER reject_chunk BEFORE INSERT ON chunks FOR EACH ROW WHEN (NEW.document_id = '"
                + id + "') EXECUTE FUNCTION reject_chunk()");
        try {
            jdbc.update("UPDATE documents SET status = 'UPLOADED', attempt = 0, queued_at = NULL WHERE id = ?", id);
            relay.wake();

            JsonNode end = awaitFinished(id);
            assertThat(end.get("status").asString()).isEqualTo("FAILED");
            assertThat(end.get("failureReason").asString()).contains("several tries");
            assertThat(jdbc.queryForObject("SELECT attempt FROM documents WHERE id = ?", Integer.class, id))
                    .as("the first delivery and max-redeliveries repeats").isEqualTo(4);
        } finally {
            jdbc.execute("DROP TRIGGER reject_chunk ON chunks");
        }

        assertThat(post("/documents/" + id + "/retry")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(awaitFinished(id).get("status").asString()).isEqualTo("READY");  // the cause is gone
    }

    @Test
    void aDocumentNobodyFinishesIsSentAgain() throws Exception {
        UUID id = upload("stuck.pdf", SampleFiles.pdf("x"));
        awaitFinished(id);
        // Its worker is gone and its message too; only the age shows that something is wrong.
        jdbc.update("UPDATE documents SET status = 'PROCESSING', claimed_at = now() - interval '3 hours' WHERE id = ?", id);

        relay.wake();

        assertThat(awaitFinished(id).get("status").asString()).isEqualTo("READY");
    }

    private JsonNode awaitFinished(UUID id) {
        return await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100))
                .until(() -> document(id), d -> List.of("READY", "FAILED").contains(d.get("status").asString()));
    }

    private JsonNode document(UUID id) throws Exception {
        return body(mvc.get().uri("/documents/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange());
    }

    private UUID upload(String filename, byte[] bytes) throws Exception {
        MvcTestResult result = mvc.post().uri("/documents").multipart()
                .file(new MockMultipartFile("file", filename, null, bytes))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        return UUID.fromString(body(result).get("id").asString());
    }

    private MvcTestResult post(String uri) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private UUID me() throws Exception {
        return UUID.fromString(body(mvc.get().uri("/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()).get("id").asString());
    }

    private String newUserToken() throws Exception {
        String body = "{\"email\": \"ingest-" + UUID.randomUUID() + "@example.com\", \"password\": \"correct horse battery\"}";
        mvc.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
        return body(mvc.post().uri("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body).exchange())
                .get("accessToken").asString();
    }

    private JsonNode body(MvcTestResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }
}
