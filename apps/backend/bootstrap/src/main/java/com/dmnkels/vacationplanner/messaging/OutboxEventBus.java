package com.dmnkels.vacationplanner.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.dmnkels.vacationplanner.common.domain.DomainEvent;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.outbox.OutboxEntry;
import com.dmnkels.vacationplanner.common.outbox.OutboxRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * EventBus-Implementierung über das Outbox-Pattern: jedes Event wird (transaktional
 * mit dem Geschäfts-Schreibzugriff) in der outbox-Tabelle gespeichert. Der
 * {@link OutboxRelay} liefert es asynchron zuverlässig an die Handler aus (ADR-0014).
 */
@Component
public class OutboxEventBus implements EventBus {

    private final OutboxRepository outbox;
    private final ObjectMapper objectMapper;

    public OutboxEventBus(OutboxRepository outbox) {
        this.outbox = outbox;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.findAndRegisterModules(); // z.B. JavaTimeModule für Instant
        this.objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Override
    public void publish(DomainEvent event) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            UUID id = event.eventId() != null ? event.eventId() : UUID.randomUUID();
            outbox.append(new OutboxEntry(id, event.getClass().getSimpleName(), event.aggregateId(),
                    payload, safeOccurredAt(event)));
        } catch (Exception e) {
            throw new IllegalStateException("Event konnte nicht serialisiert werden: " + event, e);
        }
    }

    private static Instant safeOccurredAt(DomainEvent event) {
        Instant t = event.occurredAt();
        return t != null ? t : Instant.now();
    }
}
