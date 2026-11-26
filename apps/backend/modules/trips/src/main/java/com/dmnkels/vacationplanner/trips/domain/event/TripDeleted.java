package com.dmnkels.vacationplanner.trips.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** Ein Trip wurde gelöscht; abhängige Module räumen ihre Daten auf (ADR-0008). */
public record TripDeleted(
        UUID tripId,
        UUID eventId,
        Instant occurredAt) implements DomainEvent {

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
