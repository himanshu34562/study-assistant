package io.github.himanshu34562.study.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * Upload to READY through the whole app, with the real worker thread and the fake embedder. Not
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
    private IngestionQueue queue;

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

    @Test
    void aDocumentInterruptedByACrashIsPickedUpAgain() throws Exception {
        UUID id = upload("crash.pdf", SampleFiles.pdf("survives a crash"));
        awaitFinished(id);
        // What the database looks like if the app died in the middle: no event, no worker.
        jdbc.update("UPDATE documents SET status = 'PROCESSING' WHERE id = ?", id);

        queue.recover();
        queue.sweep();  // (the scheduled sweep may beat us to it, so UPLOADED is not asserted)

        assertThat(awaitFinished(id).get("status").asString()).isEqualTo("READY");
    }

    @Test
    void onlyOneWorkerCanClaimADocument() throws Exception {
        UUID id = upload("claim.pdf", SampleFiles.pdf("x"));
        awaitFinished(id);
        assertThat(documents.claim(id)).isEmpty();  // already done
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
