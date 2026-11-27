package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt die Unterkunfts-Optionen eines gelöschten Trips (idempotent). */
@Component("accommodationTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final AccommodationService service;

    public TripDeletedHandler(AccommodationService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "accommodation.trip-deleted";
    }

    @Override
    public String eventType() {
        return "TripDeleted";
    }

    @Override
    public void handle(EventEnvelope event) {
        service.deleteByTrip(event.aggregateId());
    }
}
