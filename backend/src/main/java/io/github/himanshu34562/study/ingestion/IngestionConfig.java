package io.github.himanshu34562.study.ingestion;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The ingestion module's settings and its chunker (a plain class, so it is made a bean here). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IngestionProperties.class)
class IngestionConfig {

    @Bean
    TextChunker textChunker(IngestionProperties properties) {
        return new TextChunker(properties.chunkSize(), properties.chunkOverlap());
    }
}
