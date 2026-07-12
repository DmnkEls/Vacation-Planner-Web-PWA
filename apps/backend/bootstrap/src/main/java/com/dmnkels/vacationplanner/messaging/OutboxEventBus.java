package com.dmnkels.vacationplanner.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.dmnkels.vacationplanner.common.domain.DomainEvent;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.outbox.OutboxEntry;
import com.dmnkels.vacationplanner.common.outbox.OutboxRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * EventBus-Implementierung über das Outbox-Pattern: jedes Event wird (transaktional
 * mit dem Geschäfts-Schreibzugriff) in der outbox-Tabelle gespeichert. Der
 * {@link OutboxRelay} liefert es asynchron zuverlässig an NATS aus.
 *
 * <p>Damit wird das Versprechen aus ADR-0003 eingelöst: Port bleibt stabil,
 * Implementierung wurde von InMemory (M1) auf zuverlässiges Outbox (M3) getauscht,
 * ohne dass Aufrufer (TripService) angefasst wurden.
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
            outbox.append(new OutboxEntry(event.getClass().getSimpleName(), payload, safeOccurredAt(event)));
        } catch (Exception e) {
            throw new IllegalStateException("Event konnte nicht serialisiert werden: " + event, e);
        }
    }

    private static Instant safeOccurredAt(DomainEvent event) {
        Instant t = event.occurredAt();
        return t != null ? t : Instant.now();
    }
}
