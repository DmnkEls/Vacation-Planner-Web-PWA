package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt die Packliste eines gelöschten Trips (idempotent). */
@Component("packingTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final PackingService service;

    public TripDeletedHandler(PackingService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "packing.trip-deleted";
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
