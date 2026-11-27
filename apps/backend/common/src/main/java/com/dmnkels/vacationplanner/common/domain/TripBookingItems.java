package com.dmnkels.vacationplanner.common.domain;

import java.util.UUID;

/**
 * Port: was an einer Reise schon fix gebucht ist. Die Zahlen entscheiden, ob eine Reise
 * auf {@code BOOKED} wechseln darf. Implementierungen kommen aus den Fachmodulen, ohne
 * dass sie das Modul {@code trips} kennen müssen (ADR-0002): gebuchte Unterkunfts-Optionen
 * (#19) und Strecken (#21); ohne Implementierung zählt beides 0.
 */
public interface TripBookingItems {

    long countAccommodations(UUID tripId);

    long countRoutes(UUID tripId);
}
