package com.dmnkels.vacationplanner.trips.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record TripCreated(
        UUID tripId,
        UUID organizerId,
        UUID eventId,
        Instant occurredAt,
        String title) implements DomainEvent {

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
