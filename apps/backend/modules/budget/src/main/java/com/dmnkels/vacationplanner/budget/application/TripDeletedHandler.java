package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.common.events.EventHandler;
import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import org.springframework.stereotype.Component;

/** Entfernt alle Kostenpositionen eines gelöschten Trips (idempotent). */
@Component("budgetTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final BudgetService service;

    public TripDeletedHandler(BudgetService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "budget.trip-deleted";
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
