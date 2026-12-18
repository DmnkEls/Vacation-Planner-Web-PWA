package com.dmnkels.vacationplanner.activities.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Ein Ausflug mit Uhrzeit findet am nächsten Tag statt und wurde noch nicht angekündigt. Das Modul
 * {@code notifications} macht daraus einen Eintrag im Benachrichtigungskanal und eine Push-Nachricht.
 */
public record ActivityReminderDue(
        UUID eventId,
        UUID tripId,
        UUID activityId,
        String title,
        LocalDate date,
        LocalTime startTime,
        String placeName,
        Instant occurredAt) implements DomainEvent {

    /** Typname im Event-Envelope. */
    public static final String TYPE = "ActivityReminderDue";

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
