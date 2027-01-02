package io.github.himanshu34562.study;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A freshly signed-up user calling the API through MockMvc. For integration tests. */
public final class ApiClient {

    private static final JsonMapper JSON = new JsonMapper();

    private final MockMvcTester mvc;
    private final String token;

    public ApiClient(MockMvcTester mvc) {
        this.mvc = mvc;
        String body = "{\"email\": \"" + UUID.randomUUID() + "@example.com\", \"password\": \"correct horse battery\"}";
        mvc.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
        token = json(mvc.post().uri("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body).exchange())
                .get("accessToken").asString();
    }

    public MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header("Authorization", "Bearer " + token).exchange();
    }

    public MvcTestResult post(String uri, String body) {
        return mvc.post().uri(uri).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    public MvcTestResult patch(String uri, String body) {
        return mvc.patch().uri(uri).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    public MvcTestResult delete(String uri) {
        return mvc.delete().uri(uri).header("Authorization", "Bearer " + token).exchange();
    }

    /** Uploads and waits until the document is READY. */
    public UUID uploadReady(String filename, byte[] bytes) {
        UUID id = UUID.fromString(json(mvc.post().uri("/documents").multipart()
                .file(new MockMultipartFile("file", filename, null, bytes))
                .header("Authorization", "Bearer " + token).exchange()).get("id").asString());
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).until(
                () -> json(get("/documents/" + id)).get("status").asString().equals("READY"));
        return id;
    }

    public static JsonNode json(MvcTestResult result) {
        return JSON.readTree(result.getResponse().getContentAsByteArray());
    }
}
