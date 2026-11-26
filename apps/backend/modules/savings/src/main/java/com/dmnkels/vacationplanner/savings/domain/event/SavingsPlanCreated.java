package com.dmnkels.vacationplanner.savings.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SavingsPlanCreated(
        UUID planId,
        UUID eventId,
        Instant occurredAt,
        UUID tripId,
        UUID userId,
        BigDecimal targetAmount) implements DomainEvent {

    @Override
    public UUID aggregateId() {
        return planId;
    }
}
