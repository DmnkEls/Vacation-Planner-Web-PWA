package com.dmnkels.vacationplanner.activities.interfaces.rest;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Gewünschte Reihenfolge eines Tages: alle Aktivitäten dieses Tages, in Reihenfolge. */
public record ActivityOrderRequest(
        @NotNull(message = "Das Datum fehlt.") LocalDate date,
        @NotNull(message = "Die Reihenfolge fehlt.") List<@NotNull UUID> ids) {
}
