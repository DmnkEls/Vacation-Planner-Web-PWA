package com.dmnkels.vacationplanner.trips.interfaces.rest;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * Neuer möglicher Zeitraum (#17): Start und Ende sind Pflicht, die Markierung „bevorzugt“ optional
 * (fehlt das Feld, ist der Zeitraum eine Alternative).
 */
public record TripPeriodOptionRequest(
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        boolean preferred) {
}
