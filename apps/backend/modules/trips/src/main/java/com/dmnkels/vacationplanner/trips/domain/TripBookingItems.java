package com.dmnkels.vacationplanner.trips.domain;

import java.util.UUID;

/**
 * Port: was an einer Reise schon fix gebucht ist. Die Zahlen entscheiden, ob eine Reise
 * auf {@code BOOKED} wechseln darf. Implementierungen kommen mit den Modulen für
 * Unterkünfte (#20) und Strecken (#21); ohne Implementierung zählt beides 0.
 */
public interface TripBookingItems {

    long countAccommodations(UUID tripId);

    long countRoutes(UUID tripId);
}
