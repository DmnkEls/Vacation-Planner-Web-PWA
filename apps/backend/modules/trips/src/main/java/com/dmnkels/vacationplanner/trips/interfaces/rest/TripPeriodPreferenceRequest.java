package com.dmnkels.vacationplanner.trips.interfaces.rest;

import jakarta.validation.constraints.NotNull;

/** Ändert nur die Markierung eines möglichen Zeitraums (#17). */
public record TripPeriodPreferenceRequest(@NotNull Boolean preferred) {
}
