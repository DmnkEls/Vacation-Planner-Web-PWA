package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.domain.TripBookingItems;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.itinerary.domain.Airport;
import com.dmnkels.vacationplanner.itinerary.domain.AirportDirectory;
import com.dmnkels.vacationplanner.itinerary.domain.Route;
import com.dmnkels.vacationplanner.itinerary.domain.RouteCost;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.RouteRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Strecken einer Reise (#21): Anreise, Abreise und Wege unterwegs.
 *
 * <p>Jede Änderung nennt die tripId mit – eine Strecke aus einer anderen Reise gilt als „nicht
 * vorhanden“ (schützt vor ID-Raten, ADR-0007). Flughäfen werden beim Speichern über das
 * {@link AirportDirectory} aufgelöst: ein bekannter IATA-Code liefert Name, Stadt und Koordinaten,
 * ein unbekannt bleibt frei erfassbar. Jede Strecke zählt über {@link TripBookingItems} für den
 * Status „gebucht“ der Reise.
 */
@Service
public class ItineraryService implements TripBookingItems {

    /** Mehr als 100 Strecken hat keine Reise – danach heißt es: zuerst aufräumen. */
    static final int MAX_ROUTES_PER_TRIP = 100;

    private final RouteRepository routes;
    private final AirportDirectory airports;
    private final TripFacts trips;

    public ItineraryService(RouteRepository routes, AirportDirectory airports, TripFacts trips) {
        this.routes = routes;
        this.airports = airports;
        this.trips = trips;
    }

    @Transactional
    public Route add(UUID tripId, RouteInput in) {
        if (routes.countByTripId(tripId) >= MAX_ROUTES_PER_TRIP) {
            throw new IllegalStateException("Mehr als " + MAX_ROUTES_PER_TRIP
                    + " Strecken passen nicht an eine Reise – lösche zuerst eine.");
        }
        return routes.save(toRoute(UUID.randomUUID(), tripId, in, Instant.now()));
    }

    /** Alle Strecken der Reise nach Abfahrtszeit. */
    @Transactional(readOnly = true)
    public List<Route> list(UUID tripId) {
        return routes.findByTripId(tripId);
    }

    /** Die Strecken eines Tages – für den Tagesplan (#23). */
    @Transactional(readOnly = true)
    public List<Route> listOnDay(UUID tripId, LocalDate day) {
        return routes.findByTripIdOnDay(tripId, day);
    }

    /** Ersetzt alle Details; id, tripId und Anlegezeitpunkt bleiben. */
    @Transactional
    public Route update(UUID tripId, UUID routeId, RouteInput in) {
        Route current = load(tripId, routeId);
        return routes.save(toRoute(current.id(), tripId, in, current.createdAt()));
    }

    @Transactional
    public void remove(UUID tripId, UUID routeId) {
        routes.deleteById(load(tripId, routeId).id());
    }

    /** Räumt die Strecken eines gelöschten Trips auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        routes.deleteByTripId(tripId);
    }

    /** Jede erfasste Strecke ist eine gebuchte Wegstrecke (Port für den Status „gebucht“, #15). */
    @Override
    @Transactional(readOnly = true)
    public long countRoutes(UUID tripId) {
        return routes.countByTripId(tripId);
    }

    @Override
    public long countAccommodations(UUID tripId) {
        return 0;
    }

    /** Der Flughafen zu einem IATA-Code; leer, wenn der Code nicht im Verzeichnis steht. */
    @Transactional(readOnly = true)
    public Optional<Airport> findAirport(String code) {
        String normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        return airports.findByCode(normalized);
    }

    private Route toRoute(UUID id, UUID tripId, RouteInput in, Instant createdAt) {
        return new Route(id, tripId, in.mode(), resolved(in.from()), resolved(in.to()), in.departureAt(),
                in.arrivalAt(), in.number(), in.bookingReference(), in.seat(), in.luggage(), cost(tripId, in),
                in.link(), in.notes(), createdAt, in.carKind());
    }

    /**
     * Löst einen Flughafen über das Verzeichnis auf: ein bekannter Code liefert Name, Stadt und
     * Koordinaten; ein unbekannt bleibt frei erfassbar und heißt dann wie sein Code.
     */
    private RoutePlace resolved(RoutePlace place) {
        if (place == null || place.code() == null) {
            return place;
        }
        return airports.findByCode(place.code()).map(Airport::toPlace).orElseGet(place::withCodeAsName);
    }

    /** Kosten prüfen und an die Reiserwährung binden (fehlende Währung = Reiserwährung). */
    private RouteCost cost(UUID tripId, RouteInput in) {
        RouteCost cost = RouteCost.of(in.amount(), in.currency(), in.exchangeRate());
        return cost == null ? null : cost.inTripCurrency(trips.factOfOrDefault(tripId).currency());
    }

    private Route load(UUID tripId, UUID routeId) {
        return routes.findById(routeId)
                .filter(r -> r.tripId().equals(tripId))
                .orElseThrow(() -> new RouteNotFoundException(routeId));
    }
}
