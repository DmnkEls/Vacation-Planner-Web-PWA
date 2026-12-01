package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.itinerary.domain.Route;
import com.dmnkels.vacationplanner.itinerary.domain.RouteRepository;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Meldet die Flüge einer Reise an die Fristenliste (#22): Am Abflugtag ist Boarding – der Tag der Abfahrt, gerechnet
 * in der Zeitzone des Abflughorts. Andere Strecken (Auto, Zug, Schiff) haben keine Frist.
 */
@Component
public class ItineraryDeadlines implements TripDeadlines {

    public static final String BOARDING = "ROUTE_BOARDING";

    private final RouteRepository routes;

    public ItineraryDeadlines(RouteRepository routes) {
        this.routes = routes;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripDeadline> deadlinesOf(UUID tripId) {
        List<TripDeadline> deadlines = new ArrayList<>();
        for (Route route : routes.findByTripId(tripId)) {
            if (route.mode() == TravelMode.FLIGHT) {
                deadlines.add(new TripDeadline(route.departureDay(), BOARDING, route.id(), title(route), null, null));
            }
        }
        deadlines.sort(Comparator.comparing(TripDeadline::dueOn).thenComparing(TripDeadline::title));
        return deadlines;
    }

    private static String title(Route route) {
        String title = "Flug " + route.from().code() + " → " + route.to().code();
        return route.number() == null ? title : title + " (" + route.number() + ")";
    }
}
