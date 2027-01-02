package io.github.himanshu34562.study.ingestion;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

/**
 * The two queues. Spring creates them on the first connection if they don't exist yet. RabbitMQ
 * refuses to change the arguments of an existing queue: to change one, delete the queue first
 * (nothing is lost, unfinished documents are sent again) or use a new name.
 */
@Configuration(proxyBeanMethods = false)
class IngestionMessaging {

    static final String QUEUE = "documents.ingest";
    static final String DEAD = "documents.ingest.dead";

    /** Messages as JSON, readable in RabbitMQ's web page. Without it: Java's own serialization. */
    @Bean
    JacksonJsonMessageConverter jsonMessages(JsonMapper json) {
        return new JacksonJsonMessageConverter(json);
    }

    /**
     * Quorum queue: messages are on disk, and RabbitMQ counts the deliveries of each one. A message
     * that is still not done after the limit goes to DEAD, so it can't go round forever.
     */
    @Bean
    Queue ingestQueue(IngestionProperties properties) {
        return QueueBuilder.durable(QUEUE).quorum()
                .deliveryLimit(properties.maxRedeliveries())
                // "" is the default exchange, which delivers to the queue named by the routing key.
                .deadLetterExchange("").deadLetterRoutingKey(DEAD)
                // RabbitMQ 4.3 or newer: wait before a failed message is delivered again. Without it,
                // all tries would be over in milliseconds, long before a database is back.
                .withArgument("x-delayed-retry-type", "failed")
                .withArgument("x-delayed-retry-min", properties.retryDelay().toMillis())
                .withArgument("x-delayed-retry-max", properties.retryDelay().multipliedBy(6).toMillis())
                .build();
    }

    @Bean
    Queue deadIngestQueue(IngestionProperties properties) {
        return QueueBuilder.durable(DEAD).quorum()
                .withArgument("x-delayed-retry-type", "failed")
                .withArgument("x-delayed-retry-min", properties.retryDelay().toMillis())
                .withArgument("x-delayed-retry-max", properties.retryDelay().multipliedBy(6).toMillis())
                .build();
    }
}
