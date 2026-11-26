package com.dmnkels.vacationplanner.trips.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record TripPublished(
        UUID tripId,
        UUID eventId,
        Instant occurredAt) implements DomainEvent {

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
