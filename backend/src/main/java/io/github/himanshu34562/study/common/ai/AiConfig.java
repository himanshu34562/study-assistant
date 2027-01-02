package io.github.himanshu34562.study.common.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.himanshu34562.study.common.limit.TokenBucket;

/** Picks the AI providers from the settings. The rest of the app sees only the interfaces. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({GeminiProperties.class, EmbeddingProperties.class, ChatProperties.class})
class AiConfig {

    @Bean
    EmbeddingProvider embeddingProvider(EmbeddingProperties properties, GeminiProperties gemini, TokenBucket buckets) {
        return switch (properties.provider()) {
            case FAKE -> new FakeEmbedder(FakeEmbedder.DEFAULT_DIMENSIONS, properties.fakeDelay());
            case GEMINI -> new GeminiEmbedder(new GeminiClient(gemini, properties.timeout()), properties.model(),
                    new Retrier(properties.retry(), Thread::sleep,
                            requests -> buckets.take("gemini:documents", properties.limit(), requests)),
                    new Retrier(properties.queryRetry(), Thread::sleep,
                            requests -> buckets.take("gemini:queries", properties.queryLimit(), requests)));
        };
    }

    @Bean
    ChatProvider chatProvider(ChatProperties properties, GeminiProperties gemini, TokenBucket buckets) {
        return switch (properties.provider()) {
            case FAKE -> new FakeChat();
            case GEMINI -> {
                GeminiClient client = new GeminiClient(gemini, properties.timeout());
                ChatProvider main = geminiChat(client, properties.model(), properties, buckets);
                String fallback = properties.fallbackModel();
                yield fallback == null || fallback.isBlank() ? main
                        : new FallbackChat(main, geminiChat(client, fallback, properties, buckets));
            }
        };
    }

    private static GeminiChat geminiChat(GeminiClient client, String model, ChatProperties properties,
            TokenBucket buckets) {
        return new GeminiChat(client, model, properties.maxOutputTokens(), new Retrier(properties.retry(),
                Thread::sleep, requests -> buckets.take("gemini:" + model, properties.limit(), requests)));
    }
}
