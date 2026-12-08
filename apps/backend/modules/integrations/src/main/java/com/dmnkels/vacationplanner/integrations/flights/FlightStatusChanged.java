package com.dmnkels.vacationplanner.integrations.flights;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Flug hat sich geändert (#159): Verspätung, Ausfall oder Umleitung. Das Modul {@code notifications} legt daraus
 * eine Meldung im Kanal der Reise an und schickt sie per Web Push an alle Teilnehmer.
 */
public record FlightStatusChanged(UUID eventId, UUID tripId, UUID routeId, String title, String body, Instant occurredAt)
        implements DomainEvent {

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
