package com.dmnkels.vacationplanner.itinerary.domain;

import java.util.Optional;

/**
 * Port: das Flughafen-Verzeichnis. Erkennt einen IATA-Code und liefert Name, Stadt und
 * Koordinaten (#21). Keine Fahrplanauskunft – die würde eine freie Quelle voraussetzen, die
 * ADR-0015 bisher nicht bestätigt.
 */
public interface AirportDirectory {

    /** Der Flughafen mit diesem Code; leer, wenn der Code nicht im Verzeichnis steht. */
    Optional<Airport> findByCode(String iata);
}
