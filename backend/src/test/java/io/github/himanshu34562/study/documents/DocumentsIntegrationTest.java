package io.github.himanshu34562.study.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;

import io.github.himanshu34562.study.TestcontainersConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Upload, list and fetch through the real app (security, multipart, service, disk, Postgres).
 * Users are created through the public API, like a real client. Rows roll back after each test;
 * files stay under target/test-uploads (mvn clean removes them).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@RecordApplicationEvents  // collects events published during each test
class DocumentsIntegrationTest {

    private static final byte[] PDF = "%PDF-1.7\n1 0 obj << >> endobj\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StorageProperties storageProperties;

    @Autowired
    private ApplicationEvents events;

    private String token;

    @BeforeEach
    void signIn() throws Exception {
        token = newUserToken();
    }

    // Signs up a fresh user and logs in; returns the access token.
    private String newUserToken() throws Exception {
        String email = "docs-" + UUID.randomUUID() + "@example.com";
        String body = "{\"email\": \"" + email + "\", \"password\": \"correct horse battery\"}";
        mvc.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
        MvcTestResult login = mvc.post().uri("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(body).exchange();
        return json.readTree(login.getResponse().getContentAsString()).get("accessToken").asString();
    }

    private MvcTestResult upload(String asToken, MockMultipartFile file) {
        return mvc.post().uri("/documents").multipart().file(file)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + asToken).exchange();
    }

    private static MockMultipartFile pdf(String filename) {
        return new MockMultipartFile("file", filename, "application/pdf", PDF);
    }

    private JsonNode body(MvcTestResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private MvcTestResult get(String uri, String asToken) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + asToken).exchange();
    }

    @Test
    void uploadReturns202AndStoresRowFileAndEvent() throws Exception {
        MvcTestResult result = upload(token, pdf("Lecture 1.pdf"));

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        JsonNode doc = body(result);
        UUID id = UUID.fromString(doc.get("id").asString());
        assertThat(result).hasHeader(HttpHeaders.LOCATION, "/documents/" + id);
        assertThat(doc.get("filename").asString()).isEqualTo("Lecture 1.pdf");
        assertThat(doc.get("contentType").asString()).isEqualTo("application/pdf");
        assertThat(doc.get("sizeBytes").asLong()).isEqualTo(PDF.length);
        assertThat(doc.get("status").asString()).isEqualTo("UPLOADED");
        assertThat(doc.has("storageKey")).isFalse();  // internal detail never leaves the server

        // The bytes are on disk under <dir>/<ownerId>/<id>, exactly as sent.
        try (Stream<Path> files = Files.walk(storageProperties.dir())) {
            Path stored = files.filter(p -> p.getFileName().toString().equals(id.toString())).findFirst().orElseThrow();
            assertThat(Files.readAllBytes(stored)).isEqualTo(PDF);
        }
        // Phase 2's ingestion will react to this event.
        assertThat(events.stream(DocumentUploaded.class)).singleElement()
                .extracting(DocumentUploaded::documentId).isEqualTo(id);
        // And the Location really points at it.
        assertThat(get("/documents/" + id, token)).hasStatus(HttpStatus.OK);
    }

    @Test
    void typeComesFromTheBytesNotFromTheClient() throws Exception {
        MockMultipartFile lying = new MockMultipartFile("file", "notes.pdf", "text/plain", PDF);

        assertThat(body(upload(token, lying)).get("contentType").asString()).isEqualTo("application/pdf");
    }

    @Test
    void renamedExecutableIs415AndLeavesNoTempFile() throws Exception {
        byte[] elf = {0x7F, 'E', 'L', 'F', 2, 1, 1, 0, 0, 0};
        MockMultipartFile fake = new MockMultipartFile("file", "totally-a.pdf", "application/pdf", elf);

        assertThat(upload(token, fake))
                .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(events.stream(DocumentUploaded.class)).isEmpty();
        Path tmp = storageProperties.dir().resolve(".tmp");
        try (Stream<Path> left = Files.exists(tmp) ? Files.list(tmp) : Stream.empty()) {
            assertThat(left).isEmpty();
        }
    }

    @Test
    void emptyOrMissingFileIs400() {
        assertThat(upload(token, new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0])))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(mvc.post().uri("/documents").multipart()
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void fileOverTheLimitIs413() {
        // MockMvc skips Tomcat's multipart limit, so this exercises the service's own check.
        byte[] big = Arrays.copyOf(PDF, (int) storageProperties.maxFileSize().toBytes() + 1);

        assertThat(upload(token, new MockMultipartFile("file", "big.pdf", "application/pdf", big)))
                .hasStatus(HttpStatus.CONTENT_TOO_LARGE)
                .bodyJson().extractingPath("$.detail").isEqualTo("The file is larger than 25 MB.");
    }

    @Test
    void uploadWithoutTokenIs401() {
        assertThat(mvc.post().uri("/documents").multipart().file(pdf("a.pdf"))).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void someoneElsesDocumentIs404AndNotListed() throws Exception {
        UUID mine = UUID.fromString(body(upload(token, pdf("mine.pdf"))).get("id").asString());
        String stranger = newUserToken();

        assertThat(get("/documents/" + mine, stranger))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.detail").isEqualTo("Document not found.");
        assertThat(body(get("/documents", stranger)).get("items")).isEmpty();
    }

    @Test
    void unknownIdIs404() {
        assertThat(get("/documents/" + UUID.randomUUID(), token)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void listIsNewestFirstAndPagesWithACursor() throws Exception {
        for (String name : new String[] {"first.pdf", "second.pdf", "third.pdf"}) {
            upload(token, pdf(name));
        }

        JsonNode page1 = body(get("/documents?limit=2", token));
        assertThat(page1.get("items")).extracting(item -> item.get("filename").asString())
                .containsExactly("third.pdf", "second.pdf");
        String cursor = page1.get("nextBefore").asString();

        JsonNode page2 = body(get("/documents?limit=2&before=" + cursor, token));
        assertThat(page2.get("items")).extracting(item -> item.get("filename").asString())
                .containsExactly("first.pdf");
        assertThat(page2.get("nextBefore").isNull()).isTrue();  // last page
    }

    @Test
    void limitOutsideOneToHundredIs400() {
        assertThat(get("/documents?limit=0", token)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get("/documents?limit=101", token)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult delete(String id, String asToken) {
        return mvc.delete().uri("/documents/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + asToken).exchange();
    }

    @Test
    void deletingRemovesTheRowAndTheFile() throws Exception {
        String id = body(upload(token, pdf("old.pdf"))).get("id").asString();

        assertThat(delete(id, newUserToken())).hasStatus(HttpStatus.NOT_FOUND);  // not yours
        assertThat(delete(id, token)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(get("/documents/" + id, token)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(delete(id, token)).hasStatus(HttpStatus.NOT_FOUND);
        try (Stream<Path> files = Files.walk(storageProperties.dir())) {
            assertThat(files.map(p -> p.getFileName().toString())).doesNotContain(id);
        }
    }

    @Test
    void aDocumentBeingProcessedCannotBeDeleted() throws Exception {
        String id = body(upload(token, pdf("busy.pdf"))).get("id").asString();
        jdbc.update("UPDATE documents SET status = 'PROCESSING' WHERE id = ?", UUID.fromString(id));

        assertThat(delete(id, token)).hasStatus(HttpStatus.CONFLICT);
        assertThat(get("/documents/" + id, token)).hasStatusOk();
    }
}
