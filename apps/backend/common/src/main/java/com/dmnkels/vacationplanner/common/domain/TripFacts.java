package com.dmnkels.vacationplanner.common.domain;

import java.util.List;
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

    /**
     * Ids aller Reisen – für Arbeiten über alle Reisen hinweg (z. B. der tägliche Erinnerungslauf der Fristenliste,
     * #22). Absichtlich ohne Vorgabe: eine Implementierung, die nichts meldet, würde Erinnerungen still abschalten.
     */
    List<UUID> allTripIds();

    /**
     * Alle Reisen des Nutzers mit festem Zeitraum (#33): Reserviert, festgelegt, gebucht oder archiviert – diese
     * Tage sind bei der Urlaubstage-Planung verplant. Ideen ohne Zeitraum fehlen. Ohne Umsetzung leer.
     */
    default List<TripOutline> fixedTripsOf(UUID userId) {
        return List.of();
    }

    /** Ziel einer Reise als Koordinaten. */
    record Destination(double latitude, double longitude) {
    }

    /** Ziel der Reise, wenn eines mit Koordinaten festgelegt ist (z. B. für die Zeitzone importierter Bahnfahrten). */
    default Optional<Destination> destinationOf(UUID tripId) {
        return Optional.empty();
    }

    /** Umriss einer Reise (Titel, fester Zeitraum, mögliche Zeiträume); leer, wenn es sie nicht gibt. */
    default Optional<TripOutline> outlineOf(UUID tripId) {
        return Optional.empty();
    }
}
