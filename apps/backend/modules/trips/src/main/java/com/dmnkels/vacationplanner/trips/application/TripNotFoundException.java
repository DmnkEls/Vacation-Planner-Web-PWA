package com.dmnkels.vacationplanner.trips.application;

import java.util.UUID;

/** Wird vom Controller in HTTP 404 übersetzt. */
public class TripNotFoundException extends RuntimeException {

    private final UUID tripId;

    public TripNotFoundException(UUID tripId) {
        super("Trip nicht gefunden: " + tripId);
        this.tripId = tripId;
    }

    public UUID tripId() {
        return tripId;
    }
}
