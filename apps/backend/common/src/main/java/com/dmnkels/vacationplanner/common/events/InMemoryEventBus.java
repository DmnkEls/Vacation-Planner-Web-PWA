package com.dmnkels.vacationplanner.common.events;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Platzhalter-Implementierung für M1: loggt Events nur. Wird in M3 durch eine
 * NATS/JetStream-Implementierung ersetzt (gleicher Port-Typ, drop-in).
 */
@Component
public class InMemoryEventBus implements EventBus {

    private static final Logger log = LoggerFactory.getLogger(InMemoryEventBus.class);

    @Override
    public void publish(DomainEvent event) {
        log.info("[EVENT] type={} eventId={} occurredAt={}",
                event.getClass().getSimpleName(),
                event.eventId(),
                event.occurredAt());
    }
}
