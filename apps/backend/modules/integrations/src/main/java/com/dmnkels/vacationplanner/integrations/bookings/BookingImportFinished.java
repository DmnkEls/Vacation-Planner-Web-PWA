package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Import (#114) ist ausgewertet – eingetragen, ohne passende Reise oder nicht lesbar. Das Modul
 * {@code notifications} schickt daraus eine Push-Nachricht an genau den Nutzer, der geteilt hat.
 */
public record BookingImportFinished(UUID eventId, UUID importId, UUID userId, UUID tripId, String status, String title,
                                    String body, String url, Instant occurredAt) implements DomainEvent {

    public static final String TYPE = "BookingImportFinished";

    @Override
    public UUID aggregateId() {
        return importId;
    }
}
