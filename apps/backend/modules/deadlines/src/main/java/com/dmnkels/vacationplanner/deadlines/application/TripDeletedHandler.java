package com.dmnkels.vacationplanner.deadlines.application;

import com.dmnkels.vacationplanner.common.events.EventHandler;
import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import org.springframework.stereotype.Component;

/** Entfernt Häkchen, Abstände und Erinnerungs-Buchhaltung einer gelöschten Reise (idempotent). */
@Component("deadlinesTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final DeadlineService service;

    public TripDeletedHandler(DeadlineService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "deadlines.trip-deleted";
    }

    @Override
    public String eventType() {
        return "TripDeleted";
    }

    @Override
    public void handle(EventEnvelope event) {
        service.removeTrip(event.aggregateId());
    }
}
