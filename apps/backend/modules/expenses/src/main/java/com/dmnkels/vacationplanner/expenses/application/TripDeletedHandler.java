package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt alle Ausgaben eines gelöschten Trips (idempotent). */
@Component("expensesTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final ExpenseService service;

    public TripDeletedHandler(ExpenseService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "expenses.trip-deleted";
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
