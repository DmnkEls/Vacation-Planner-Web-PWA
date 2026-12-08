package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.domain.TripFlights;
import com.dmnkels.vacationplanner.itinerary.domain.RouteRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Meldet Flüge mit Flugnummer an den Flugstatus (#159); die Zeiten bleiben die des Nutzers. */
@Component
public class ItineraryFlights implements TripFlights {

    private final RouteRepository routes;

    public ItineraryFlights(RouteRepository routes) {
        this.routes = routes;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Flight> flightsDeparting(Instant from, Instant to) {
        return routes.findFlightsDeparting(from, to).stream()
                .map(r -> new Flight(r.id(), r.tripId(), r.from().code(), r.to().code(), r.number(),
                        r.departureAt(), r.arrivalAt()))
                .toList();
    }
}
