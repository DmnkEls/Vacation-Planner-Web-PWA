package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.domain.TripBookingItems;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.itinerary.domain.Airport;
import com.dmnkels.vacationplanner.itinerary.domain.AirportDirectory;
import com.dmnkels.vacationplanner.itinerary.domain.Route;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.RouteRepository;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ItineraryServiceTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID OTHER_TRIP = UUID.randomUUID();
    private static final OffsetDateTime DEPARTURE = OffsetDateTime.parse("2027-06-14T06:50:00+02:00");
    private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2027-06-14T09:15:00+01:00");

    private final TripFacts trips = mock(TripFacts.class);
    private final InMemoryRoutes routes = new InMemoryRoutes();
    private final ItineraryService service = new ItineraryService(routes, new TwoAirports(), trips);

    @BeforeEach
    void tripsCostEurosByDefault() {
        when(trips.factOfOrDefault(any())).thenReturn(new TripFact("EUR", null, null));
    }

    @Test
    void knownAirportCodesAreResolvedByNameCityAndCoordinates() {
        Route saved = service.add(TRIP, flight("ham", "lis"));

        assertThat(saved.from().code()).isEqualTo("HAM");
        assertThat(saved.from().name()).isEqualTo("Hamburg Helmut Schmidt Airport");
        assertThat(saved.from().city()).isEqualTo("Hamburg");
        assertThat(saved.from().latitude()).isEqualByComparingTo("53.630402");
        assertThat(saved.from().resolved()).isTrue();
        assertThat(saved.to().resolved()).isTrue();
        assertThat(saved.departureDay()).isEqualTo(LocalDate.of(2027, 6, 14));
    }

    @Test
    void unknownAirportCodesStayFreelyCapturable() {
        Route saved = service.add(TRIP, new RouteInput(TravelMode.FLIGHT,
                new RoutePlace("XYZ", "Flugplatz X", "Xstadt", null, null, false),
                new RoutePlace("ham", null, null, null, null, false), DEPARTURE, ARRIVAL,
                null, null, null, null, null, null, null, null, null));

        assertThat(saved.from().code()).isEqualTo("XYZ");
        assertThat(saved.from().name()).isEqualTo("Flugplatz X");
        assertThat(saved.from().city()).isEqualTo("Xstadt");
        assertThat(saved.from().resolved()).isFalse();
        assertThat(saved.to().name()).isEqualTo("Hamburg Helmut Schmidt Airport");
    }

    @Test
    void unknownCodeWithoutNameIsCalledByItsCode() {
        Route saved = service.add(TRIP, flight("XYZ", "ABC"));

        assertThat(saved.from().name()).isEqualTo("XYZ");
        assertThat(saved.to().name()).isEqualTo("ABC");
        assertThat(saved.from().resolved()).isFalse();
    }

    @Test
    void arrivalBeforeDepartureIsRejected() {
        RouteInput backwards = new RouteInput(TravelMode.TRAIN, RoutePlace.named("Hamburg Hbf", "Hamburg"),
                RoutePlace.named("Berlin Hbf", "Berlin"), ARRIVAL, DEPARTURE, "ICE 607", null, null, null,
                null, null, null, null, null);

        assertThatThrownBy(() -> service.add(TRIP, backwards))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Die Ankunft liegt vor der Abfahrt – bitte die Zeiten prüfen.");
        assertThat(routes.countByTripId(TRIP)).isZero();
    }

    @Test
    void costsAreBoundToTheTripCurrency() {
        when(trips.factOfOrDefault(TRIP)).thenReturn(new TripFact("EUR", null, null));
        RouteInput input = new RouteInput(TravelMode.TRAIN, RoutePlace.named("Hamburg Hbf", "Hamburg"),
                RoutePlace.named("Berlin Hbf", "Berlin"), DEPARTURE, ARRIVAL, "ICE 607", "ABC123", "42", "1 Koffer",
                new BigDecimal("1290"), "NOK", new BigDecimal("0.085"), "https://example.org", "Fensterplatz");

        Route saved = service.add(TRIP, input);

        assertThat(saved.cost().currency()).isEqualTo("NOK");
        assertThat(saved.cost().amountInTripCurrency()).isEqualByComparingTo("109.65");
        assertThat(saved.bookingReference()).isEqualTo("ABC123");
        assertThat(saved.seat()).isEqualTo("42");
        assertThat(saved.luggage()).isEqualTo("1 Koffer");
        assertThat(saved.notes()).isEqualTo("Fensterplatz");
        assertThat(saved.createdAt()).isNotNull();
    }

    @Test
    void foreignCurrencyWithoutRateIsRejectedBeforeSaving() {
        RouteInput input = new RouteInput(TravelMode.CAR, RoutePlace.named("Hamburg", null),
                RoutePlace.named("Berlin", null), DEPARTURE, ARRIVAL, null, null, null, null,
                new BigDecimal("120"), "DKK", null, null, null);

        assertThatThrownBy(() -> service.add(TRIP, input))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Für Kosten in DKK fehlt der Kurs: 1 DKK = ? EUR.");
        assertThat(routes.countByTripId(TRIP)).isZero();
    }

    @Test
    void listIsSortedByDepartureAndFilteredByDay() {
        service.add(TRIP, route(TravelMode.CAR, "2027-06-16T10:00:00+02:00", "2027-06-16T12:00:00+02:00"));
        service.add(TRIP, flight("ham", "lis"));
        Route nightTrain = service.add(TRIP, route(TravelMode.TRAIN, "2027-06-14T23:15:00+02:00", "2027-06-15T09:40:00+02:00"));
        service.add(OTHER_TRIP, route(TravelMode.CAR, "2027-06-14T08:00:00+02:00", "2027-06-14T09:00:00+02:00"));

        assertThat(service.list(TRIP)).extracting(r -> r.departureAt().toLocalTime())
                .containsExactly(OffsetDateTime.parse("2027-06-14T06:50:00+02:00").toLocalTime(),
                        OffsetDateTime.parse("2027-06-14T23:15:00+02:00").toLocalTime(),
                        OffsetDateTime.parse("2027-06-16T10:00:00+02:00").toLocalTime());
        assertThat(service.listOnDay(TRIP, LocalDate.of(2027, 6, 15))).extracting(Route::id).containsExactly(nightTrain.id());
        assertThat(service.listOnDay(TRIP, LocalDate.of(2027, 6, 14))).hasSize(2);
        assertThat(service.listOnDay(TRIP, LocalDate.of(2027, 6, 17))).isEmpty();
    }

    @Test
    void updateReplacesAllDetailsAndKeepsIdentity() {
        Route saved = service.add(TRIP, route(TravelMode.CAR, "2027-06-14T10:00:00+02:00", "2027-06-14T12:00:00+02:00"));
        RouteInput changed = new RouteInput(TravelMode.TRAIN, RoutePlace.named("Hamburg Hbf", "Hamburg"),
                RoutePlace.named("Berlin Hbf", "Berlin"), DEPARTURE, ARRIVAL, "ICE 607", null, null, null,
                new BigDecimal("59.90"), null, null, null, null);

        Route updated = service.update(TRIP, saved.id(), changed);

        assertThat(updated.id()).isEqualTo(saved.id());
        assertThat(updated.tripId()).isEqualTo(TRIP);
        assertThat(updated.createdAt()).isEqualTo(saved.createdAt());
        assertThat(updated.mode()).isEqualTo(TravelMode.TRAIN);
        assertThat(updated.number()).isEqualTo("ICE 607");
        assertThat(updated.cost().currency()).isEqualTo("EUR");
        assertThat(routes.countByTripId(TRIP)).isEqualTo(1);
    }

    @Test
    void routesOfAnotherTripDoNotExist() {
        Route saved = service.add(TRIP, route(TravelMode.CAR, "2027-06-14T10:00:00+02:00", "2027-06-14T12:00:00+02:00"));

        assertThatThrownBy(() -> service.update(OTHER_TRIP, saved.id(),
                new RouteInput(TravelMode.CAR, RoutePlace.named("A", null), RoutePlace.named("B", null),
                        DEPARTURE, ARRIVAL, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(RouteNotFoundException.class)
                .hasMessage("Strecke nicht gefunden: " + saved.id());
        assertThatThrownBy(() -> service.remove(OTHER_TRIP, saved.id()))
                .isInstanceOf(RouteNotFoundException.class);
        assertThat(routes.countByTripId(TRIP)).isEqualTo(1);
    }

    @Test
    void removeDeletesAndTripCleanupIsIdempotent() {
        Route first = service.add(TRIP, route(TravelMode.CAR, "2027-06-14T10:00:00+02:00", "2027-06-14T12:00:00+02:00"));
        service.add(TRIP, route(TravelMode.CAR, "2027-06-15T10:00:00+02:00", "2027-06-15T12:00:00+02:00"));

        service.remove(TRIP, first.id());
        assertThat(service.list(TRIP)).hasSize(1);

        service.deleteByTrip(TRIP);
        service.deleteByTrip(TRIP);
        assertThat(service.list(TRIP)).isEmpty();
    }

    @Test
    void everyRouteCountsForTheBookedStatus() {
        service.add(TRIP, route(TravelMode.CAR, "2027-06-14T10:00:00+02:00", "2027-06-14T12:00:00+02:00"));
        service.add(TRIP, route(TravelMode.CAR, "2027-06-15T10:00:00+02:00", "2027-06-15T12:00:00+02:00"));
        service.add(OTHER_TRIP, route(TravelMode.CAR, "2027-06-14T08:00:00+02:00", "2027-06-14T09:00:00+02:00"));

        TripBookingItems bookingItems = service;
        assertThat(bookingItems.countRoutes(TRIP)).isEqualTo(2);
        assertThat(bookingItems.countRoutes(OTHER_TRIP)).isEqualTo(1);
        assertThat(bookingItems.countAccommodations(TRIP)).isZero();
    }

    @Test
    void moreThanAHundredRoutesPerTripAreRejected() {
        for (int i = 0; i < ItineraryService.MAX_ROUTES_PER_TRIP; i++) {
            service.add(TRIP, route(TravelMode.CAR, "2027-06-14T10:00:00+02:00", "2027-06-14T12:00:00+02:00"));
        }

        assertThatThrownBy(() -> service.add(TRIP,
                route(TravelMode.CAR, "2027-06-14T10:00:00+02:00", "2027-06-14T12:00:00+02:00")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Mehr als 100 Strecken passen nicht an eine Reise – lösche zuerst eine.");
        assertThat(routes.countByTripId(TRIP)).isEqualTo(ItineraryService.MAX_ROUTES_PER_TRIP);
    }

    @Test
    void airportLookupIsCaseInsensitive() {
        assertThat(service.findAirport(" ham ")).get().extracting(Airport::name)
                .isEqualTo("Hamburg Helmut Schmidt Airport");
        assertThat(service.findAirport("XYZ")).isEmpty();
        assertThat(service.findAirport(null)).isEmpty();
    }

    private static RouteInput flight(String fromCode, String toCode) {
        return new RouteInput(TravelMode.FLIGHT,
                new RoutePlace(fromCode, null, null, null, null, false),
                new RoutePlace(toCode, null, null, null, null, false), DEPARTURE, ARRIVAL,
                "LH 123", null, null, null, null, null, null, null, null);
    }

    private static RouteInput route(TravelMode mode, String departure, String arrival) {
        return new RouteInput(mode, RoutePlace.named("Hamburg", null), RoutePlace.named("Berlin", null),
                OffsetDateTime.parse(departure), OffsetDateTime.parse(arrival), null, null, null, null,
                null, null, null, null, null);
    }

    /** Zwei Flughäfen – die echte Datei prüft {@code CsvAirportDirectoryTest}. */
    static final class TwoAirports implements AirportDirectory {

        private final Map<String, Airport> byCode = new LinkedHashMap<>();

        TwoAirports() {
            byCode.put("HAM", new Airport("HAM", "Hamburg Helmut Schmidt Airport", "Hamburg", "DE",
                    new BigDecimal("53.630402"), new BigDecimal("9.98823")));
            byCode.put("LIS", new Airport("LIS", "Lisbon Humberto Delgado Airport", "Lisbon", "PT",
                    new BigDecimal("38.7813"), new BigDecimal("-9.13592")));
        }

        @Override
        public Optional<Airport> findByCode(String iata) {
            return Optional.ofNullable(byCode.get(iata));
        }
    }

    static final class InMemoryRoutes implements RouteRepository {

        private final Map<UUID, Route> byId = new LinkedHashMap<>();

        @Override
        public Route save(Route route) {
            byId.put(route.id(), route);
            return route;
        }

        @Override
        public Optional<Route> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public List<Route> findByTripId(UUID tripId) {
            return byId.values().stream().filter(r -> r.tripId().equals(tripId))
                    .sorted(Comparator.comparing(Route::departureAt).thenComparing(Route::createdAt)).toList();
        }

        @Override
        public List<Route> findByTripIdOnDay(UUID tripId, LocalDate day) {
            return findByTripId(tripId).stream().filter(r -> r.isOn(day)).toList();
        }

        @Override
        public List<Route> findFlightsDeparting(Instant from, Instant to) {
            return byId.values().stream()
                    .filter(r -> r.mode() == TravelMode.FLIGHT && r.number() != null)
                    .filter(r -> !r.departureAt().toInstant().isBefore(from) && r.departureAt().toInstant().isBefore(to))
                    .sorted(Comparator.comparing(Route::departureAt)).toList();
        }

        @Override
        public long countByTripId(UUID tripId) {
            return byId.values().stream().filter(r -> r.tripId().equals(tripId)).count();
        }

        @Override
        public void deleteById(UUID id) {
            byId.remove(id);
        }

        @Override
        public void deleteByTripId(UUID tripId) {
            new ArrayList<>(byId.values()).stream().filter(r -> r.tripId().equals(tripId))
                    .forEach(r -> byId.remove(r.id()));
        }
    }
}
