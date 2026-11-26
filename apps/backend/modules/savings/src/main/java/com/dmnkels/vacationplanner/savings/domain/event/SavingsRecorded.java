package com.dmnkels.vacationplanner.savings.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SavingsRecorded(
        UUID planId,
        UUID eventId,
        Instant occurredAt,
        BigDecimal amount,
        BigDecimal savedTotal,
        boolean goalReached) implements DomainEvent {

    @Override
    public UUID aggregateId() {
        return planId;
    }
}
