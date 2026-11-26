package com.dmnkels.vacationplanner.messaging;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.JetStream;
import io.nats.client.Message;
import io.nats.client.PushSubscribeOptions;
import io.nats.client.api.AckPolicy;
import io.nats.client.api.ConsumerConfiguration;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Hängt für jeden {@link EventHandler} einen <b>Durable Consumer</b> mit explizitem Ack an den
 * JetStream-Stream (ADR-0010). Dadurch gilt:
 * <ul>
 *   <li>Während eines Ausfalls verpasste Events werden nach dem Start nachgeliefert.
 *   <li>Wirft ein Handler, wird die Nachricht erneut zugestellt (bis {@code maxDeliver}).
 *   <li>Die Inbox macht die at-least-once-Zustellung idempotent: pro Konsument wird jede
 *       Event-ID höchstens einmal verarbeitet, der Handler läuft in einer Transaktion.
 * </ul>
 */
@Component
public class DurableEventConsumers {

    private static final Logger log = LoggerFactory.getLogger(DurableEventConsumers.class);
    private static final int MAX_DELIVER = 6;

    private final Connection connection;
    private final List<EventHandler> handlers;
    private final InboxRepository inbox;
    private final TransactionTemplate tx;
    private final String stream;

    public DurableEventConsumers(Connection connection,
                                 List<EventHandler> handlers,
                                 InboxRepository inbox,
                                 PlatformTransactionManager transactionManager,
                                 @Value("${app.nats.stream:VACATION}") String stream) {
        this.connection = connection;
        this.handlers = handlers;
        this.inbox = inbox;
        this.tx = new TransactionTemplate(transactionManager);
        this.stream = stream;
    }

    @PostConstruct
    void start() throws Exception {
        JetStream js = connection.jetStream();
        Dispatcher dispatcher = connection.createDispatcher();
        for (EventHandler handler : handlers) {
            String subject = NatsPublisher.SUBJECT_PREFIX + handler.eventType();
            ConsumerConfiguration config = ConsumerConfiguration.builder()
                    .durable(durableName(handler))
                    .ackPolicy(AckPolicy.Explicit)
                    .ackWait(Duration.ofSeconds(30))
                    .maxDeliver(MAX_DELIVER)
                    .filterSubject(subject)
                    .build();
            PushSubscribeOptions options = PushSubscribeOptions.builder()
                    .stream(stream)
                    .configuration(config)
                    .build();
            js.subscribe(subject, dispatcher, msg -> onMessage(handler, msg), false, options);
            log.info("[EVENTS] Durable Consumer '{}' aktiv für '{}'", handler.consumerName(), subject);
        }
    }

    private void onMessage(EventHandler handler, Message msg) {
        EventEnvelope envelope;
        try {
            envelope = toEnvelope(msg);
        } catch (Exception e) {
            // unlesbare Nachricht: erneute Zustellung hilft nicht → beenden
            log.error("[EVENTS] {}: unlesbares Event auf '{}' verworfen: {}",
                    handler.consumerName(), msg.getSubject(), e.getMessage());
            msg.term();
            return;
        }
        try {
            tx.executeWithoutResult(status -> {
                if (inbox.firstTime(handler.consumerName(), envelope.eventId())) {
                    handler.handle(envelope);
                } else {
                    log.debug("[EVENTS] {}: Duplikat {} übersprungen", handler.consumerName(), envelope.eventId());
                }
            });
            msg.ack();
        } catch (Exception e) {
            log.warn("[EVENTS] {}: Verarbeitung von {} ({}) fehlgeschlagen, wird erneut zugestellt: {}",
                    handler.consumerName(), envelope.eventId(), envelope.type(), e.getMessage());
            msg.nak();
        }
    }

    private static EventEnvelope toEnvelope(Message msg) {
        var headers = msg.getHeaders();
        String messageId = headers == null ? null : headers.getFirst("Nats-Msg-Id");
        if (messageId == null) {
            throw new IllegalArgumentException("Header Nats-Msg-Id fehlt");
        }
        String aggregate = headers.getFirst(NatsPublisher.HEADER_AGGREGATE_ID);
        String occurred = headers.getFirst(NatsPublisher.HEADER_OCCURRED_AT);
        String subject = msg.getSubject();
        String type = subject.startsWith(NatsPublisher.SUBJECT_PREFIX)
                ? subject.substring(NatsPublisher.SUBJECT_PREFIX.length())
                : subject;
        return new EventEnvelope(
                UUID.fromString(messageId),
                type,
                aggregate == null ? null : UUID.fromString(aggregate),
                occurred == null ? Instant.now() : Instant.parse(occurred),
                new String(msg.getData(), StandardCharsets.UTF_8));
    }

    /** Durable-Namen dürfen weder Punkte noch Leerzeichen enthalten. */
    private static String durableName(EventHandler handler) {
        return handler.consumerName().replaceAll("[^A-Za-z0-9_-]", "-");
    }
}
