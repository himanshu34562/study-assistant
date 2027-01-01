package io.github.himanshu34562.study.common.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the AI providers from the settings. The rest of the app sees only the interfaces. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({GeminiProperties.class, EmbeddingProperties.class, ChatProperties.class})
class AiConfig {

    @Bean
    EmbeddingProvider embeddingProvider(EmbeddingProperties properties, GeminiProperties gemini) {
        return switch (properties.provider()) {
            case FAKE -> new FakeEmbedder();
            case GEMINI -> new GeminiEmbedder(new GeminiClient(gemini, properties.timeout()), properties.model(),
                    new Retrier(properties.retry(), Thread::sleep),
                    new Retrier(properties.queryRetry(), Thread::sleep));
        };
    }

    @Bean
    ChatProvider chatProvider(ChatProperties properties, GeminiProperties gemini) {
        return switch (properties.provider()) {
            case FAKE -> new FakeChat();
            case GEMINI -> {
                GeminiClient client = new GeminiClient(gemini, properties.timeout());
                Retrier retrier = new Retrier(properties.retry(), Thread::sleep);
                ChatProvider main = new GeminiChat(client, properties.model(), properties.maxOutputTokens(), retrier);
                String fallback = properties.fallbackModel();
                yield fallback == null || fallback.isBlank() ? main : new FallbackChat(main,
                        new GeminiChat(client, fallback, properties.maxOutputTokens(), retrier));
            }
        };
    }
}
