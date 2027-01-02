package io.github.himanshu34562.study.common.ai;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * One JSON call to the Gemini REST API, with every failure turned into an AiException that says
 * whether trying again makes sense. The key travels in a header, never in the URL, because URLs
 * end up in logs.
 *
 * <p>Free tier: Google may read what we send. Class notes only, nothing personal.
 */
final class GeminiClient {

    private static final Pattern RETRY_DELAY = Pattern.compile("\"retryDelay\"\\s*:\\s*\"(\\d+)(?:\\.\\d+)?s\"");
    private static final Pattern PER_DAY = Pattern.compile("\"quotaId\"\\s*:\\s*\"[^\"]*PerDay", Pattern.CASE_INSENSITIVE);

    private final RestClient http;

    GeminiClient(GeminiProperties settings, Duration timeout) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(timeout);  // without one, a silent server blocks us forever
        this.http = RestClient.builder()
                .baseUrl(settings.baseUrl())
                .requestFactory(requests)
                .defaultHeader("x-goog-api-key", settings.requireApiKey())
                .build();
    }

    /** POST /v1beta/models/{model}:{method} */
    <T> T call(String model, String method, Object body, Class<T> answer) {
        try {
            return http.post().uri("/v1beta/models/{model}:{method}", model, method)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(answer);
        } catch (RestClientResponseException e) {  // an answer, but 4xx or 5xx
            throw translate(e);
        } catch (ResourceAccessException e) {      // no answer: refused, reset or timed out
            throw new AiException("Gemini could not be reached", true, null, e);
        } catch (RestClientException e) {          // 200, but the body broke off or isn't the JSON we expect
            if (NestedExceptionUtils.getMostSpecificCause(e) instanceof IOException) {
                throw new AiException("Gemini's answer broke off", true, null, e);
            }
            throw new AiException("Gemini sent an unreadable answer", false, null, e);
        }
    }

    // 429 = too many requests, 5xx = their problem: both worth another try, unless the quota for
    // the whole day is gone. Other 4xx (bad key, bad request) would fail the same way again.
    private static AiException translate(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        String body = e.getResponseBodyAsString(StandardCharsets.UTF_8);
        if (status == 429 && PER_DAY.matcher(body).find()) {
            return new AiException("Gemini daily quota used up (HTTP 429)", false, null, e);
        }
        Matcher delay = RETRY_DELAY.matcher(body);
        Duration asked = delay.find() ? Duration.ofSeconds(Long.parseLong(delay.group(1)) + 1) : null;
        return new AiException("Gemini answered HTTP " + status, status == 429 || status >= 500, asked, e);
    }
}
