package io.github.himanshu34562.study.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import io.github.himanshu34562.study.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one check MockMvc can't do: a real Tomcat on a random port parsing a real multipart body,
 * to prove its 25 MB limit answers 413 problem+json. Slower than the MockMvc tests (a second
 * application context), so it stays a single test.
 *
 * <p>Why a raw socket and not RestClient: Tomcat answers 413 and then closes the connection
 * ("Connection: close"; it does that for 413). If the client is still writing at that moment,
 * the JDK HTTP client gets "Broken pipe" and throws away the 413 it has already received. Whether
 * that happens depends on timing and on how the client frames the body, so a RestClient test was
 * flaky while the server was fine. A socket lets us write the request byte by byte, finish
 * writing, and only then read exactly what Tomcat sent back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class UploadLimitOverHttpTest {

    private static final long LIMIT = 25L * 1024 * 1024;  // app.storage / multipart max-file-size
    private static final String BOUNDARY = "TestBoundary7MA4YWxkTrZu0gW";

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper json;

    @Test
    void tomcatRejectsAFileOver25MbWith413() throws IOException {
        String token = signUpAndLogIn();

        // A multipart/form-data body by hand: boundary line, part headers, blank line, file bytes,
        // closing boundary. The file starts like a PDF and is one byte over the limit.
        byte[] head = ("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"big.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] pdfMagic = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
        long padding = LIMIT + 1 - pdfMagic.length;
        byte[] tail = ("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        long contentLength = head.length + pdfMagic.length + padding + tail.length;

        String response;
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(30_000);  // fail instead of hanging if nothing comes back
            OutputStream out = socket.getOutputStream();
            out.write(("POST /documents HTTP/1.1\r\n"
                    + "Host: localhost\r\n"
                    + "Authorization: Bearer " + token + "\r\n"
                    + "Content-Type: multipart/form-data; boundary=" + BOUNDARY + "\r\n"
                    + "Content-Length: " + contentLength + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(head);
            out.write(pdfMagic);
            byte[] zeros = new byte[64 * 1024];
            for (long left = padding; left > 0; left -= zeros.length) {
                out.write(zeros, 0, (int) Math.min(zeros.length, left));
            }
            out.write(tail);
            out.flush();
            // Only 1 byte + the closing boundary lies past the limit, so Tomcat has read the whole
            // body before it answers: the 413 is waiting for us, nothing is still in flight.
            try (InputStream in = socket.getInputStream()) {
                response = new String(in.readAllBytes(), StandardCharsets.UTF_8);  // until Tomcat closes
            }
        }

        assertThat(response).startsWith("HTTP/1.1 413");
        assertThat(response).containsIgnoringCase("Content-Type: application/problem+json");
        assertThat(response).contains("\"status\":413");
    }

    private String signUpAndLogIn() {
        RestClient http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        String credentials = "{\"email\": \"limit-" + UUID.randomUUID()
                + "@example.com\", \"password\": \"correct horse battery\"}";
        http.post().uri("/auth/signup").contentType(MediaType.APPLICATION_JSON).body(credentials)
                .retrieve().toBodilessEntity();
        String login = http.post().uri("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body(credentials).retrieve().body(String.class);
        return json.readTree(login).get("accessToken").asString();
    }
}
