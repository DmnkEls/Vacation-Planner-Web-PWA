package com.dmnkels.vacationplanner.trips.interfaces.rest;

import java.time.LocalDate;
import java.util.UUID;

/** Möglicher Zeitraum einer Reise (#17). */
public record TripPeriodOptionResponse(
        UUID id,
        LocalDate startDate,
        LocalDate endDate,
        boolean preferred) {
}
