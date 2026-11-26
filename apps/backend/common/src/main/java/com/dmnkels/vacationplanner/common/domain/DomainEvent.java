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

    /** ID des Aggregats, das das Event ausgelöst hat (z. B. die tripId). */
    UUID aggregateId();
}
