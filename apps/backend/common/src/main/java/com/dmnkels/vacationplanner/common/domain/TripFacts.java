package com.dmnkels.vacationplanner.common.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Port: die Eckdaten einer Reise ({@link TripFact}). Die Währung ist die maßgebliche Währung für alle
 * Vergleiche, der Zeitraum der Rahmen, in dem gebuchte Unterkünfte liegen müssen. Implementierung
 * liegt im Modul {@code trips}, abhängig sind z. B. {@code accommodation} (#19, #20) und {@code budget} (#26).
 */
public interface TripFacts {

    /** Eckdaten der Reise; leer, wenn es die Reise nicht gibt. */
    Optional<TripFact> factOf(UUID tripId);

    /** Eckdaten der Reise; ohne Reise „EUR“ und kein Zeitraum. */
    default TripFact factOfOrDefault(UUID tripId) {
        return factOf(tripId).orElse(new TripFact("EUR", null, null));
    }
}
