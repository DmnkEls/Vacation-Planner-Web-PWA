package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

/** Wird global in HTTP 404 übersetzt. */
public class TripNotFoundException extends NotFoundException {

    private final UUID tripId;

    public TripNotFoundException(UUID tripId) {
        super("Trip nicht gefunden: " + tripId);
        this.tripId = tripId;
    }

    public UUID tripId() {
        return tripId;
    }
}
