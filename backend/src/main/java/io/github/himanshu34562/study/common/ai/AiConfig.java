package io.github.himanshu34562.study.common.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the embedding provider from app.embedding.provider. The rest of the app sees the interface. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EmbeddingProperties.class)
class AiConfig {

    @Bean
    EmbeddingProvider embeddingProvider(EmbeddingProperties properties) {
        return switch (properties.provider()) {
            case FAKE -> new FakeEmbedder();
            case GEMINI -> {
                String key = properties.gemini().apiKey();
                if (key == null || key.isBlank()) {
                    throw new IllegalStateException("No Gemini key: put GEMINI_API_KEY in the environment,"
                            + " or set EMBEDDING_PROVIDER=fake to run without AI");
                }
                yield new GeminiEmbedder(properties.gemini(), new Retrier(properties.retry(), Thread::sleep));
            }
        };
    }
}
