package com.dmnkels.vacationplanner.savings.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt alle Sparpläne eines gelöschten Trips (idempotent). */
@Component("savingsTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final SavingsPlanService service;

    public TripDeletedHandler(SavingsPlanService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "savings.trip-deleted";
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
