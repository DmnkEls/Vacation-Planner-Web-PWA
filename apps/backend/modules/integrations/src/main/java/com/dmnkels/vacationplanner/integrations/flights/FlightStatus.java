package com.dmnkels.vacationplanner.integrations.flights;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * Was der Anbieter zu einem Flug meldet. Plan-Zeiten sind Ortszeit am Flughafen (ohne Offset); die erwarteten Zeiten
 * haben einen Offset und sind, wenn vorhanden, die tatsächlichen, sonst die geschätzten.
 */
public record FlightStatus(String state, boolean cancelled, boolean diverted, boolean departed, boolean arrived,
                           LocalDateTime scheduledDeparture, LocalDateTime scheduledArrival,
                           OffsetDateTime expectedDeparture, OffsetDateTime expectedArrival,
                           String departureGate, String departureTerminal, String arrivalTerminal) {
}
