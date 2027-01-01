package io.github.himanshu34562.study.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import io.github.himanshu34562.study.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one check MockMvc can't do: a real Tomcat on a random port parsing a real multipart body,
 * to prove its 25 MB limit answers 413 problem+json (not a dropped connection). Slower than the
 * MockMvc tests (a second application context), so it stays a single test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class UploadLimitOverHttpTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper json;

    @Test
    void tomcatRejectsAFileOver25MbWith413() {
        RestClient http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        String credentials = "{\"email\": \"limit-" + UUID.randomUUID()
                + "@example.com\", \"password\": \"correct horse battery\"}";
        http.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON).body(credentials)
                .retrieve().toBodilessEntity();
        String token = json.readTree(http.post().uri("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(credentials).retrieve().body(String.class)).get("accessToken").asString();

        byte[] big = Arrays.copyOf("%PDF-1.7\n".getBytes(), 25 * 1024 * 1024 + 1);  // one byte over
        // One multipart part named "file". The resource must report a filename, or Spring sends
        // it as a plain form field instead of a file.
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.APPLICATION_PDF);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new HttpEntity<>(new ByteArrayResource(big) {
            @Override
            public String getFilename() {
                return "big.pdf";
            }
        }, partHeaders));

        ResponseEntity<String> response = http.post().uri("/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .retrieve()
                .onStatus(status -> true, (request, resp) -> { })  // don't throw on 4xx: we inspect it
                .toEntity(String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    }
}
