package com.dmnkels.vacationplanner.common.events;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

/**
 * Port für den Event-Bus. Aufrufer (z. B. TripService) kennen nur dieses Interface, nicht
 * die Zustellung – der Transport bleibt austauschbar (ADR-0003, ADR-0014).
 */
public interface EventBus {

    void publish(DomainEvent event);

    default void publishAll(Iterable<DomainEvent> events) {
        if (events == null) {
            return;
        }
        events.forEach(this::publish);
    }
}
