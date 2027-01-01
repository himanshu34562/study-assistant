package io.github.himanshu34562.study.common.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;

/** The app.gemini block: what embeddings and chat share. */
@Validated
@ConfigurationProperties("app.gemini")
record GeminiProperties(String apiKey, @NotBlank String baseUrl) {

    // No annotation on apiKey: a failed one would print the key at startup (P1-07). This doesn't.
    String requireApiKey() {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("No Gemini key: put GEMINI_API_KEY in the environment, or set"
                    + " EMBEDDING_PROVIDER=fake and CHAT_PROVIDER=fake to run without AI");
        }
        return apiKey;
    }

    @Override
    public String toString() {
        return "GeminiProperties[apiKey=***, baseUrl=" + baseUrl + "]";
    }
}
