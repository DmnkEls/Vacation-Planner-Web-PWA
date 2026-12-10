package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Beendet wartende Buchungsimporte einer gelöschten Reise (#191, idempotent). */
@Component("integrationsBookingImportTripDeletedHandler")
public class BookingImportTripDeletedHandler implements EventHandler {

    private final BookingImportService service;

    public BookingImportTripDeletedHandler(BookingImportService service) {
        this.service = service;
    }

    @Override
    public String consumerName() {
        return "integrations.booking-import-trip-deleted";
    }

    @Override
    public String eventType() {
        return "TripDeleted";
    }

    @Override
    public void handle(EventEnvelope event) {
        service.cancelForTrip(event.aggregateId());
    }
}
