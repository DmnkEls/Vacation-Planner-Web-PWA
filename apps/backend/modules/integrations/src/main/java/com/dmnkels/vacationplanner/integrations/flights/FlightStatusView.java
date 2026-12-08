package com.dmnkels.vacationplanner.integrations.flights;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Was die App je Flug sieht (#159): eingetragene („planned“) und erwartete Zeiten nebeneinander, mit Offset am Ort.
 * Die Verspätung ist die Differenz in Minuten (negativ = früher). Fehlt eine erwartete Zeit, weiß der Anbieter
 * noch nichts.
 */
public record FlightStatusView(UUID routeId, String flight, String state, boolean cancelled, boolean diverted,
                               boolean departed, boolean arrived, OffsetDateTime plannedDeparture,
                               OffsetDateTime expectedDeparture, OffsetDateTime plannedArrival,
                               OffsetDateTime expectedArrival, Integer departureDelayMinutes,
                               Integer arrivalDelayMinutes, String departureGate, String departureTerminal,
                               String arrivalTerminal, Instant checkedAt) {
}
