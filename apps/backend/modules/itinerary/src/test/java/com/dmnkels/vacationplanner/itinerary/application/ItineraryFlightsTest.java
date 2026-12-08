package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.domain.TripFlights;
import com.dmnkels.vacationplanner.itinerary.domain.Route;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.RouteRepository;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Flüge mit Flugnummer für den Flugstatus (#159): Zeiten bleiben die des Nutzers. */
class ItineraryFlightsTest {

    private final RouteRepository routes = mock(RouteRepository.class);
    private final ItineraryFlights flights = new ItineraryFlights(routes);

    @Test
    void meldetFlugnummerStreckeUndEingetrageneZeiten() {
        UUID trip = UUID.randomUUID();
        Route route = new Route(UUID.randomUUID(), trip, TravelMode.FLIGHT,
                new RoutePlace("FRA", "Frankfurt", "Frankfurt am Main", null, null, true),
                new RoutePlace("NRT", "Narita", "Tokio", null, null, true),
                OffsetDateTime.parse("2027-01-18T11:20+01:00"), OffsetDateTime.parse("2027-01-19T09:05+09:00"),
                "JL 408", null, null, null, null, null, null, null);
        Instant from = Instant.parse("2027-01-17T00:00:00Z");
        Instant to = Instant.parse("2027-01-20T00:00:00Z");
        when(routes.findFlightsDeparting(from, to)).thenReturn(List.of(route));

        List<TripFlights.Flight> result = flights.flightsDeparting(from, to);

        assertThat(result).singleElement().satisfies(f -> {
            assertThat(f.routeId()).isEqualTo(route.id());
            assertThat(f.tripId()).isEqualTo(trip);
            assertThat(f.fromCode()).isEqualTo("FRA");
            assertThat(f.toCode()).isEqualTo("NRT");
            assertThat(f.number()).isEqualTo("JL 408");
            assertThat(f.departureAt()).isEqualTo(OffsetDateTime.parse("2027-01-18T11:20+01:00"));
            assertThat(f.arrivalAt()).isEqualTo(OffsetDateTime.parse("2027-01-19T09:05+09:00"));
        });
    }
}
