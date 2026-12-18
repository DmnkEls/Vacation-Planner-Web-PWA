package com.dmnkels.vacationplanner.activities.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Ein Ausflug mit Uhrzeit steht an, und die Erinnerung dieser Person ist fällig. Das Modul {@code notifications}
 * stellt sie als Push nur an {@code recipientId} zu.
 */
public record ActivityReminderDue(
        UUID eventId,
        UUID tripId,
        UUID activityId,
        String title,
        LocalDate date,
        LocalTime startTime,
        String placeName,
        int daysBefore,
        UUID recipientId,
        Instant occurredAt) implements DomainEvent {

    /** Typname im Event-Envelope. */
    public static final String TYPE = "ActivityReminderDue";

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
