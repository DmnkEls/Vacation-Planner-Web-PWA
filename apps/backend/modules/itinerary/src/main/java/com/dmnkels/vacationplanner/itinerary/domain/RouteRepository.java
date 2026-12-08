package com.dmnkels.vacationplanner.itinerary.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RouteRepository {

    Route save(Route route);

    Optional<Route> findById(UUID id);

    /** Alle Strecken der Reise nach Abfahrtszeit (dann Anlegezeitpunkt). */
    List<Route> findByTripId(UUID tripId);

    /** Die Strecken, die an diesem Tag abfahren, ankommen oder unterwegs sind. */
    List<Route> findByTripIdOnDay(UUID tripId, LocalDate day);

    /** Flüge mit Flugnummer, die zwischen {@code from} (einschließlich) und {@code to} (ausschließlich) abheben (#159). */
    List<Route> findFlightsDeparting(Instant from, Instant to);

    long countByTripId(UUID tripId);

    void deleteById(UUID id);

    void deleteByTripId(UUID tripId);
}
