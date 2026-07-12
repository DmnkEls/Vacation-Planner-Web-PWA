package com.dmnkels.vacationplanner.messaging;

import io.nats.client.Connection;
import io.nats.client.impl.NatsMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Publisht Outbox-Einträge an NATS JetStream (Subject vacation.events.{type}).
 * Die Nachricht wird gleichzeitig im Stream VACATION persistiert UND an alle
 * Live-Subscriber (Core-Dispatcher) zugestellt.
 */
@Component
public class NatsPublisher {

    private static final Logger log = LoggerFactory.getLogger(NatsPublisher.class);
    private static final String SUBJECT_PREFIX = "vacation.events.";

    private final Connection connection;

    public NatsPublisher(Connection connection) {
        this.connection = connection;
    }

    public void publish(String type, String payload, String messageId) {
        String subject = SUBJECT_PREFIX + type;
        try {
            NatsMessage msg = NatsMessage.builder()
                    .subject(subject)
                    .data(payload.getBytes(StandardCharsets.UTF_8))
                    .build();
            io.nats.client.JetStream js = connection.jetStream();
            io.nats.client.api.PublishAck ack = js.publish(msg);
            log.debug("[NATS] published subject={} messageId={} seq={}", subject, messageId, ack.getSeqno());
        } catch (Exception e) {
            throw new IllegalStateException("Publish an NATS fehlgeschlagen: " + subject, e);
        }
    }
}
