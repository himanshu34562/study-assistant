package io.github.himanshu34562.study.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import io.github.himanshu34562.study.TestcontainersConfiguration;
import io.github.himanshu34562.study.ingestion.SampleFiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phase 2's goal over a real connection: upload a PDF, hear on the open stream that it is ready.
 * MockMvc can't show this: it has no socket that stays open.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@Timeout(60)  // reading a stream that never speaks would hang forever
class NotificationStreamOverHttpTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper json;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private NotificationStreams streams;

    private final HttpClient client = HttpClient.newHttpClient();
    private final List<InputStream> opened = new ArrayList<>();
    private RestClient http;
    private String token;
    private UUID me;

    @BeforeEach
    void signIn() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        token = newUserToken();
        me = UUID.fromString(get("/me").get("id").asString());
    }

    @AfterEach
    void closeStreams() throws IOException {
        for (InputStream in : opened) {
            in.close();
        }
        client.shutdownNow();
    }

    @Test
    void theOpenStreamHearsThatATwentyPagePdfIsReady() throws Exception {
        HttpResponse<InputStream> response = connect(token, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE));
        BufferedReader reader = reader(response);
        assertThat(reader.readLine()).isEqualTo(":connected");

        String[] pages = new String[20];
        java.util.Arrays.setAll(pages, i -> "Page number " + (i + 1));
        String documentId = upload("lecture.pdf", SampleFiles.pdf(pages));

        Event event = nextEvent(reader);
        assertThat(event.name()).isEqualTo("notification");
        assertThat(event.data().get("type").asString()).isEqualTo("DOCUMENT_READY");
        assertThat(event.data().get("documentId").asString()).isEqualTo(documentId);
        assertThat(event.data().get("message").asString()).isEqualTo("lecture.pdf is ready.");
        assertThat(event.data().has("userId")).isFalse();
        // Told after the commit: by now the status is visible to everyone.
        assertThat(get("/documents/" + documentId).get("status").asString()).isEqualTo("READY");
    }

    @Test
    void aReconnectGetsOnlyWhatItMissed() throws Exception {
        upload("one.pdf", SampleFiles.pdf("one"));
        await().atMost(Duration.ofSeconds(20)).until(() -> get("/notifications").size() == 1);
        String seen = get("/notifications").get(0).get("id").asString();
        upload("two.pdf", "%PDF-1.7 rubbish".getBytes());
        await().atMost(Duration.ofSeconds(20)).until(() -> get("/notifications").size() == 2);

        Event event = nextEvent(reader(connect(token, seen)));

        assertThat(event.id()).isNotEqualTo(seen);
        assertThat(event.data().get("type").asString()).isEqualTo("DOCUMENT_FAILED");
        assertThat(event.data().get("message").asString()).startsWith("two.pdf could not be processed. ");
    }

    @Test
    void otherPeoplesNewsStaysPrivate() throws Exception {
        BufferedReader mine = reader(connect(token, null));
        mine.readLine();
        String myToken = token;
        token = newUserToken();
        upload("theirs.pdf", SampleFiles.pdf("x"));
        await().atMost(Duration.ofSeconds(20)).until(() -> get("/notifications").size() == 1);
        token = myToken;
        upload("mine.pdf", SampleFiles.pdf("y"));

        assertThat(nextEvent(mine).data().get("message").asString()).isEqualTo("mine.pdf is ready.");
        assertThat(get("/notifications")).hasSize(1);
    }

    @Test
    void theStreamEndsNormallyWhenTheTokenExpires() throws Exception {
        Instant now = Instant.now();
        String shortLived = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("study-assistant").subject(me.toString())
                        .issuedAt(now).expiresAt(now.plusSeconds(2)).build())).getTokenValue();
        BufferedReader reader = reader(connect(shortLived, null));

        while (reader.readLine() != null) {
            // null = the server closed the response properly; a cut connection would throw
        }

        await().atMost(Duration.ofSeconds(5)).until(() -> streams.count(me) == 0);
    }

    @Test
    void theSixthStreamIsRefusedAndAClosedOneFreesItsPlace() throws Exception {
        for (int i = 0; i < NotificationStreams.MAX_PER_USER; i++) {
            assertThat(connect(token, null).statusCode()).isEqualTo(200);
        }
        HttpResponse<InputStream> refused = connect(token, null);
        assertThat(refused.statusCode()).isEqualTo(429);
        assertThat(refused.headers().firstValue("Content-Type")).hasValue("application/problem+json");

        opened.getFirst().close();
        // The server only notices when it writes.
        await().atMost(Duration.ofSeconds(10)).until(() -> {
            streams.heartbeat();
            return streams.count(me) == NotificationStreams.MAX_PER_USER - 1;
        });
    }

    @Test
    void badRequestsAreRefusedBeforeAStreamOpens() throws Exception {
        assertThat(connect("nonsense", null).statusCode()).isEqualTo(401);
        assertThat(connect(token, "not-a-uuid").statusCode()).isEqualTo(400);
        assertThat(streams.count(me)).isZero();
    }

    private record Event(String id, String name, JsonNode data) {}

    /** Reads up to the next blank line that ends an event; comment lines are skipped. */
    private Event nextEvent(BufferedReader reader) throws IOException {
        String id = null;
        String name = null;
        String data = null;
        for (String line; (line = reader.readLine()) != null;) {
            if (line.isEmpty() && data != null) {
                return new Event(id, name, json.readTree(data));
            } else if (line.startsWith("id:")) {
                id = line.substring(3);
            } else if (line.startsWith("event:")) {
                name = line.substring(6);
            } else if (line.startsWith("data:")) {
                data = line.substring(5);
            }
        }
        throw new AssertionError("the stream ended without an event");
    }

    private HttpResponse<InputStream> connect(String bearer, String lastEventId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                + "/notifications/stream")).header("Authorization", "Bearer " + bearer)
                .header("Accept", "text/event-stream");
        if (lastEventId != null) {
            request.header("Last-Event-ID", lastEventId);
        }
        HttpResponse<InputStream> response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        opened.add(response.body());
        return response;
    }

    private static BufferedReader reader(HttpResponse<InputStream> response) {
        return new BufferedReader(new InputStreamReader(response.body()));
    }

    private JsonNode get(String uri) {
        return json.readTree(http.get().uri(uri).header("Authorization", "Bearer " + token)
                .retrieve().body(String.class));
    }

    private String upload(String filename, byte[] bytes) {
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        return json.readTree(http.post().uri("/documents").contentType(MediaType.MULTIPART_FORM_DATA)
                .header("Authorization", "Bearer " + token).body(form).retrieve().body(String.class))
                .get("id").asString();
    }

    private String newUserToken() {
        String credentials = "{\"email\": \"stream-" + UUID.randomUUID()
                + "@example.com\", \"password\": \"correct horse battery\"}";
        http.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON).body(credentials)
                .retrieve().toBodilessEntity();
        return json.readTree(http.post().uri("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(credentials).retrieve().body(String.class)).get("accessToken").asString();
    }
}
