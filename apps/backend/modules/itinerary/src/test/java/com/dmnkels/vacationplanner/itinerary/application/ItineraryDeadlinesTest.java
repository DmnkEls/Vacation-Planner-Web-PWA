package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.itinerary.domain.Route;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.RouteRepository;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ItineraryDeadlinesTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final RoutePlace HAM = new RoutePlace("HAM", "Flughafen Hamburg", "Hamburg", null, null, true);
    private static final RoutePlace FCO = new RoutePlace("FCO", "Fiumicino", "Rom", null, null, true);
    private static final RoutePlace HAUPTBAHNHOF = new RoutePlace(null, "Hauptbahnhof", "Hamburg", null, null, false);

    private final RouteRepository routes = mock(RouteRepository.class);
    private final ItineraryDeadlines deadlines = new ItineraryDeadlines(routes);

    @Test
    void gemeldetWerdenNurFluegeAmTagDerAbfahrtInDerZeitzoneDesAbflughofs() {
        // Abflug 06:10 Ortszeit: Boarding am Tag der Abfahrt (13.6.); der Rückflug ohne Flugnummer
        Route hinflug = route(TravelMode.FLIGHT, HAM, FCO, "2027-06-13T06:10+02:00", "2027-06-13T08:40+02:00", "FR 1234");
        Route rueckflug = route(TravelMode.FLIGHT, FCO, HAM, "2027-06-27T21:50+02:00", "2027-06-28T00:10+02:00", null);
        Route zug = route(TravelMode.TRAIN, HAUPTBAHNHOF, HAUPTBAHNHOF, "2027-06-12T09:00+02:00", "2027-06-12T09:20+02:00", null);
        when(routes.findByTripId(TRIP)).thenReturn(List.of(zug, rueckflug, hinflug));

        List<TripDeadlines.TripDeadline> result = deadlines.deadlinesOf(TRIP);

        assertThat(result).extracting(TripDeadlines.TripDeadline::dueOn, TripDeadlines.TripDeadline::title)
                .containsExactly(tuple(LocalDate.of(2027, 6, 13), "Flug HAM → FCO (FR 1234)"),
                        tuple(LocalDate.of(2027, 6, 27), "Flug FCO → HAM"));
        assertThat(result).allMatch(d -> ItineraryDeadlines.BOARDING.equals(d.kind()));
        assertThat(result).allMatch(d -> d.amountInTripCurrency() == null && d.doneOn() == null);
        assertThat(result.get(0).referenceId()).isEqualTo(hinflug.id());
    }

    private static Route route(TravelMode mode, RoutePlace from, RoutePlace to, String departure, String arrival,
                               String number) {
        return new Route(UUID.randomUUID(), TRIP, mode, from, to, OffsetDateTime.parse(departure),
                OffsetDateTime.parse(arrival), number, null, null, null, null, null, null, null);
    }
}
