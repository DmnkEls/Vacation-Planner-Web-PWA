package com.dmnkels.vacationplanner.common.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Marker/Contract für alle Domain-Events. Implementiert typischerweise von Records
 * in den jeweiligen Bounded Contexts (z.B. {@code trips.domain.event.TripCreated}).
 */
public interface DomainEvent {
    UUID eventId();

    Instant occurredAt();
}
