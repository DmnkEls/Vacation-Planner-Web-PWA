package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt die Strecken eines gelöschten Trips (idempotent). */
@Component("itineraryTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final ItineraryService service;

    public TripDeletedHandler(ItineraryService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "itinerary.trip-deleted";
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
