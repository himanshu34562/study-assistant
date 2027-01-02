package io.github.himanshu34562.study.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * Takes messages from the queue. RabbitMQ keeps a message until this side acknowledges it: Spring
 * does that when the method returns, and hands the message back when it throws. If the whole
 * process dies, RabbitMQ sees the connection close and delivers the message again. So every
 * message arrives at least once, and sometimes twice.
 *
 * <p>app.ingestion.consume=false switches this off, for a process that only serves the web.
 */
@Component
class IngestionListener {

    private static final Logger log = LoggerFactory.getLogger(IngestionListener.class);

    private final Ingestor ingestor;

    IngestionListener(Ingestor ingestor) {
        this.ingestor = ingestor;
    }

    @RabbitListener(queues = IngestionMessaging.QUEUE, concurrency = "${app.ingestion.workers}",
            autoStartup = "${app.ingestion.consume}")
    void process(IngestDocument message, @Header(AmqpHeaders.REDELIVERED) boolean redelivered) {
        ingestor.process(message.documentId(), redelivered);
    }

    /** Delivered too often without success: tell the user instead of trying forever. */
    @RabbitListener(queues = IngestionMessaging.DEAD, concurrency = "1", autoStartup = "${app.ingestion.consume}")
    void giveUp(IngestDocument message) {
        log.error("Giving up on document {}: too many failed tries", message.documentId());
        ingestor.giveUp(message.documentId());
    }
}
