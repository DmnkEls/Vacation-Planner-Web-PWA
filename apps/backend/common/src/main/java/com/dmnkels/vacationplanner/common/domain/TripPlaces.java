package com.dmnkels.vacationplanner.common.domain;

import java.util.List;
import java.util.UUID;

/**
 * Port: Orte einer Reise mit Koordinaten, für die die App Listen aus fremden Diensten zeigt (Restaurants,
 * Unternehmungen in der Nähe). Damit holt der Hintergrund diese Listen schon, bevor jemand danach fragt. Umsetzung
 * in den Fachmodulen (heute {@code accommodation}); ohne Umsetzung bleibt es beim Reiseziel.
 */
public interface TripPlaces {

    /** Ein Ort als Koordinaten. */
    record Spot(double latitude, double longitude) {
    }

    /** Orte der Reise, die noch im Rennen sind (verworfene Unterkünfte fehlen). */
    List<Spot> spotsOf(UUID tripId);
}
