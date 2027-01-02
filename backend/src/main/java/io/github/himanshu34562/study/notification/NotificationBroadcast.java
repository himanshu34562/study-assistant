package io.github.himanshu34562.study.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

/**
 * Brings a notification to the process that has the user's open stream. A document may be processed
 * in one process while the browser is connected to another, and nobody knows which one, so every
 * process gets every notification and passes it on if it has a stream for that user.
 *
 * <p>Nothing here is stored or confirmed: the notification is in the database already, so a lost
 * push only means that the user sees it at the next page load or reconnect.
 */
@Component
class NotificationBroadcast {

    static final String EXCHANGE = "notifications";

    private static final Logger log = LoggerFactory.getLogger(NotificationBroadcast.class);

    private final RabbitTemplate rabbit;
    private final NotificationStreams streams;

    NotificationBroadcast(RabbitTemplate rabbit, NotificationStreams streams) {
        this.rabbit = rabbit;
        this.streams = streams;
    }

    void send(Notification notification) {
        try {
            rabbit.convertAndSend(EXCHANGE, "", notification);
        } catch (AmqpException e) {
            log.warn("RabbitMQ is not available, only this process's streams get the notification: {}", e.getMessage());
            streams.push(notification);
        }
    }

    // #{...} reads the name from the bean below: it is random, and different in every process.
    @RabbitListener(queues = "#{myNotifications.name}")
    void receive(Notification notification) {
        streams.push(notification);
    }

    /** A fanout exchange copies each message to every queue bound to it: here one per process. */
    @Configuration(proxyBeanMethods = false)
    static class Topology {

        @Bean
        FanoutExchange notificationExchange() {
            return new FanoutExchange(EXCHANGE);
        }

        /** Only this connection can use it, and it disappears together with the process. */
        @Bean
        Queue myNotifications() {
            return new AnonymousQueue();
        }

        @Bean
        Binding notificationBinding(Queue myNotifications, FanoutExchange notificationExchange) {
            return BindingBuilder.bind(myNotifications).to(notificationExchange);
        }
    }
}
