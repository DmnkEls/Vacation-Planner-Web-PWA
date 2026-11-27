package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

/** Wird global in HTTP 404 übersetzt. */
public class PeriodOptionNotFoundException extends NotFoundException {

    private final UUID tripId;
    private final UUID optionId;

    public PeriodOptionNotFoundException(UUID tripId, UUID optionId) {
        super("Möglicher Zeitraum nicht gefunden: " + optionId);
        this.tripId = tripId;
        this.optionId = optionId;
    }

    public UUID tripId() {
        return tripId;
    }

    public UUID optionId() {
        return optionId;
    }
}
