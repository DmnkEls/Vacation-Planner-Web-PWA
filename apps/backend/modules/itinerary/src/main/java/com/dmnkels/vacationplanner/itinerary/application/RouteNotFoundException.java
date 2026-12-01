package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

public class RouteNotFoundException extends NotFoundException {

    public RouteNotFoundException(UUID routeId) {
        super("Strecke nicht gefunden: " + routeId);
    }
}
