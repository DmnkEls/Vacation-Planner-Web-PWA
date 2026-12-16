package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt die Packliste eines gelöschten Trips (idempotent). */
@Component("packingTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final PackingService service;
    private final PackingShareService shares;

    public TripDeletedHandler(PackingService service, PackingShareService shares) {
        this.service = service;
        this.shares = shares;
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
        shares.deleteByTrip(event.aggregateId());
    }
}
