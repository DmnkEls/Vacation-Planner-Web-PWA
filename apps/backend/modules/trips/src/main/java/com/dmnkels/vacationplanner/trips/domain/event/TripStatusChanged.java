package com.dmnkels.vacationplanner.trips.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** Der Status einer Reise hat sich geändert (#15), z. B. IDEA → RESERVED. */
public record TripStatusChanged(
        UUID tripId,
        String from,
        String to,
        UUID eventId,
        Instant occurredAt) implements DomainEvent {

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
