package com.dmnkels.vacationplanner.integrations.flights;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt den Flugstatus einer gelöschten Reise (idempotent). */
@Component("integrationsFlightStatusTripDeletedHandler")
public class FlightStatusTripDeletedHandler implements EventHandler {

    private final FlightStatusService service;

    public FlightStatusTripDeletedHandler(FlightStatusService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "integrations.flight-status-trip-deleted";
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
