package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import jakarta.validation.constraints.NotNull;

/** Statuswechsel einer Reise (#15); der Zielstatus muss im Statusmodell erreichbar sein (sonst 422). */
public record ChangeTripStatusRequest(@NotNull TripStatus status) {
}
