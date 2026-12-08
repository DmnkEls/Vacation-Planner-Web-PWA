package com.dmnkels.vacationplanner.common.domain;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Port für den Flugstatus (#159): das Modul {@code itinerary} meldet, welche Flüge mit Flugnummer in einem Zeitfenster
 * abheben. Das Modul {@code integrations} fragt dazu den Status ab, ohne die Strecken selbst zu kennen (ADR-0002).
 * Ohne Umsetzung gibt es keine Flüge.
 */
public interface TripFlights {

    /**
     * Ein Flug mit Flugnummer. Zeiten sind die, die der Nutzer eingetragen hat – mit Ortszeit und Offset am Ort.
     *
     * @param number Flugnummer wie eingetragen, z. B. {@code LH 400}
     */
    record Flight(UUID routeId, UUID tripId, String fromCode, String toCode, String number,
                  OffsetDateTime departureAt, OffsetDateTime arrivalAt) {
    }

    /** Flüge mit Flugnummer, die zwischen {@code from} (einschließlich) und {@code to} (ausschließlich) abheben. */
    List<Flight> flightsDeparting(Instant from, Instant to);
}
