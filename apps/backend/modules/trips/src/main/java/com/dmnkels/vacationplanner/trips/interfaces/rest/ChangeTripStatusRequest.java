package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Statuswechsel einer Reise (#15); der Zielstatus muss im Statusmodell erreichbar sein (sonst 422).
 * {@code periodId} wird nur beim Reservieren ausgewertet (#18): der genannte mögliche Zeitraum wird der
 * reservierte; fehlt er, bleibt es beim bisherigen Zeitraum der Reise.
 */
public record ChangeTripStatusRequest(@NotNull TripStatus status, UUID periodId) {
}
