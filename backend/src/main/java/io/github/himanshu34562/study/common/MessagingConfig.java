package io.github.himanshu34562.study.common;

import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

/** How every module's messages look on RabbitMQ. Spring Boot uses this bean to send and to receive. */
@Configuration(proxyBeanMethods = false)
class MessagingConfig {

    /** JSON, readable in RabbitMQ's web page. Without it: Java's own serialization. */
    @Bean
    JacksonJsonMessageConverter jsonMessages(JsonMapper json) {
        return new JacksonJsonMessageConverter(json);
    }
}
