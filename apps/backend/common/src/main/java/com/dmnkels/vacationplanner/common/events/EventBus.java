package com.dmnkels.vacationplanner.common.events;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

/**
 * Port für den Event-Bus. Die Implementierung wird in M3 auf NATS/JetStream
 * umgestellt, ohne dass Aufrufer (z.B. TripService) angefasst werden müssen
 * (siehe ADR-0003).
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
