package com.dmnkels.vacationplanner.messaging;

import io.nats.client.Connection;
import io.nats.client.JetStream;
import io.nats.client.PublishOptions;
import io.nats.client.api.PublishAck;
import io.nats.client.impl.Headers;
import io.nats.client.impl.NatsMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Publisht Outbox-Einträge an NATS JetStream (Subject {@code vacation.events.<Typ>}).
 * Die Outbox-ID wird als {@code Nats-Msg-Id} mitgegeben: sendet der Relay ein Event nach einem
 * Fehler erneut, verwirft JetStream das Duplikat innerhalb des Dedup-Fensters.
 */
@Component
public class NatsPublisher {

    public static final String SUBJECT_PREFIX = "vacation.events.";
    public static final String HEADER_AGGREGATE_ID = "Aggregate-Id";
    public static final String HEADER_OCCURRED_AT = "Occurred-At";

    private static final Logger log = LoggerFactory.getLogger(NatsPublisher.class);

    private final Connection connection;

    public NatsPublisher(Connection connection) {
        this.connection = connection;
    }

    public void publish(OutboxEntity event) {
        String subject = SUBJECT_PREFIX + event.getType();
        try {
            Headers headers = new Headers();
            if (event.getAggregateId() != null) {
                headers.add(HEADER_AGGREGATE_ID, event.getAggregateId().toString());
            }
            headers.add(HEADER_OCCURRED_AT, event.getOccurredAt().toString());
            NatsMessage msg = NatsMessage.builder()
                    .subject(subject)
                    .headers(headers)
                    .data(event.getPayload().getBytes(StandardCharsets.UTF_8))
                    .build();
            PublishOptions options = PublishOptions.builder()
                    .messageId(event.getId().toString())
                    .build();
            JetStream js = connection.jetStream();
            PublishAck ack = js.publish(msg, options);
            log.debug("[NATS] published subject={} id={} seq={} duplicate={}",
                    subject, event.getId(), ack.getSeqno(), ack.isDuplicate());
        } catch (Exception e) {
            throw new IllegalStateException("Publish an NATS fehlgeschlagen: " + subject, e);
        }
    }
}
