package com.dmnkels.vacationplanner.itinerary.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final OffsetDateTime DEPARTURE = OffsetDateTime.parse("2027-06-14T09:30:00+02:00");
    private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2027-06-14T12:05:00+01:00");

    @Test
    void arrivalMustNotBeBeforeDeparture() {
        assertThatThrownBy(() -> route(TravelMode.TRAIN, RoutePlace.named("Hamburg Hbf", "Hamburg"),
                RoutePlace.named("Berlin Hbf", "Berlin"), DEPARTURE, DEPARTURE.minusMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Die Ankunft liegt vor der Abfahrt – bitte die Zeiten prüfen.");

        Route sameMinute = route(TravelMode.TRAIN, RoutePlace.named("A", null), RoutePlace.named("B", null),
                DEPARTURE, DEPARTURE);
        assertThat(sameMinute.duration()).isEqualTo(Duration.ZERO);
    }

    @Test
    void flightsNeedTwoDifferentAirportCodes() {
        RoutePlace ham = new RoutePlace("HAM", null, null, null, null, false);
        RoutePlace lisbon = RoutePlace.named("Lisboa", "Lissabon");

        assertThatThrownBy(() -> route(TravelMode.FLIGHT, ham, lisbon, DEPARTURE, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Bei einem Flug brauchen Abflug und Ankunft einen Flughafencode (3 Buchstaben), z. B. HAM.");
        assertThatThrownBy(() -> route(TravelMode.FLIGHT, ham, ham, DEPARTURE, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Abflug und Ankunft sind derselbe Flughafen – bitte das Ziel prüfen.");

        RoutePlace lis = new RoutePlace("LIS", null, null, null, null, false);
        assertThat(route(TravelMode.FLIGHT, ham, lis, DEPARTURE, ARRIVAL).mode()).isEqualTo(TravelMode.FLIGHT);
    }

    @Test
    void otherModesNeedNamedPlaces() {
        assertThatThrownBy(() -> route(TravelMode.CAR, new RoutePlace(null, " ", null, null, null, false),
                RoutePlace.named("Lissabon", null), DEPARTURE, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Start und Ziel brauchen einen Namen – Adresse, Bahnhof oder Hafen.");
        assertThatThrownBy(() -> route(TravelMode.CAR, RoutePlace.named("Hamburg", null),
                new RoutePlace(null, null, null, null, null, false), DEPARTURE, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void modeAndPlacesAreMandatory() {
        assertThatThrownBy(() -> route(null, RoutePlace.named("A", null), RoutePlace.named("B", null),
                DEPARTURE, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Die Verkehrsart der Strecke fehlt.");
        assertThatThrownBy(() -> route(TravelMode.CAR, null, RoutePlace.named("B", null), DEPARTURE, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Der Start der Strecke fehlt.");
        assertThatThrownBy(() -> route(TravelMode.CAR, RoutePlace.named("A", null), null, DEPARTURE, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Das Ziel der Strecke fehlt.");
        assertThatThrownBy(() -> route(TravelMode.CAR, RoutePlace.named("A", null), RoutePlace.named("B", null),
                null, ARRIVAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Abfahrt und Ankunft gehören zur Strecke – trag beide Zeiten ein.");
    }

    @Test
    void daysAreCountedInTheLocalTimeOfEachPlace() {
        Route flight = route(TravelMode.FLIGHT, new RoutePlace("HAM", null, null, null, null, false),
                new RoutePlace("LIS", null, null, null, null, false), DEPARTURE, ARRIVAL);

        assertThat(flight.departureDay()).isEqualTo(LocalDate.of(2027, 6, 14));
        // 12:05 +01:00 in Lissabon – am Ankunftsort noch derselbe Tag
        assertThat(flight.arrivalDay()).isEqualTo(LocalDate.of(2027, 6, 14));
        assertThat(flight.spansDays()).isFalse();
        assertThat(flight.duration()).isEqualTo(Duration.ofMinutes(215));
    }

    @Test
    void overnightRoutesBelongToBothDays() {
        Route nightTrain = route(TravelMode.TRAIN, RoutePlace.named("München Hbf", "München"),
                RoutePlace.named("Roma Termini", "Rom"),
                OffsetDateTime.parse("2027-06-14T23:15:00+02:00"), OffsetDateTime.parse("2027-06-15T09:40:00+02:00"));

        assertThat(nightTrain.spansDays()).isTrue();
        assertThat(nightTrain.isOn(LocalDate.of(2027, 6, 13))).isFalse();
        assertThat(nightTrain.isOn(LocalDate.of(2027, 6, 14))).isTrue();
        assertThat(nightTrain.isOn(LocalDate.of(2027, 6, 15))).isTrue();
        assertThat(nightTrain.isOn(LocalDate.of(2027, 6, 16))).isFalse();
    }

    @Test
    void anEastboundFlightBelongsToItsDepartureDayAndItsLocalArrivalDay() {
        // Frankfurt 14.6. 10:00, Tokio 15.6. 06:00 Ortszeit – in der Zeitzone der Abfahrt wäre es noch der 14.6.
        Route toTokyo = route(TravelMode.FLIGHT, new RoutePlace("FRA", null, null, null, null, false),
                new RoutePlace("NRT", null, null, null, null, false),
                OffsetDateTime.parse("2027-06-14T10:00:00+02:00"), OffsetDateTime.parse("2027-06-15T06:00:00+09:00"));

        assertThat(toTokyo.departureDay()).isEqualTo(LocalDate.of(2027, 6, 14));
        assertThat(toTokyo.arrivalDay()).isEqualTo(LocalDate.of(2027, 6, 15));
        assertThat(toTokyo.spansDays()).isTrue();
        assertThat(toTokyo.isOn(LocalDate.of(2027, 6, 14))).isTrue();
        assertThat(toTokyo.isOn(LocalDate.of(2027, 6, 15))).isTrue();
        assertThat(toTokyo.isOn(LocalDate.of(2027, 6, 16))).isFalse();
    }

    @Test
    void acrossTheDateLineBothDaysCountThoughTheArrivalIsTheEarlierOne() {
        // Auckland 27.6. 08:00, Honolulu 26.6. 17:30 Ortszeit – die Ankunft liegt auf dem Vortag
        Route toHonolulu = route(TravelMode.FLIGHT, new RoutePlace("AKL", null, null, null, null, false),
                new RoutePlace("HNL", null, null, null, null, false),
                OffsetDateTime.parse("2027-06-27T08:00:00+12:00"), OffsetDateTime.parse("2027-06-26T17:30:00-10:00"));

        assertThat(toHonolulu.departureDay()).isEqualTo(LocalDate.of(2027, 6, 27));
        assertThat(toHonolulu.arrivalDay()).isEqualTo(LocalDate.of(2027, 6, 26));
        assertThat(toHonolulu.isOn(LocalDate.of(2027, 6, 25))).isFalse();
        assertThat(toHonolulu.isOn(LocalDate.of(2027, 6, 26))).isTrue();
        assertThat(toHonolulu.isOn(LocalDate.of(2027, 6, 27))).isTrue();
        assertThat(toHonolulu.isOn(LocalDate.of(2027, 6, 28))).isFalse();
    }

    @Test
    void textFieldsAreTrimmedAndBlankBecomesNull() {
        Route route = new Route(UUID.randomUUID(), TRIP, TravelMode.FERRY, RoutePlace.named("Kiel", null),
                RoutePlace.named("Oslo", null), DEPARTURE, ARRIVAL, "  Color Line  ", "", " ", "1 Koffer",
                null, "https://example.org", "  Fensterplatz  ", null);

        assertThat(route.number()).isEqualTo("Color Line");
        assertThat(route.bookingReference()).isNull();
        assertThat(route.seat()).isNull();
        assertThat(route.luggage()).isEqualTo("1 Koffer");
        assertThat(route.notes()).isEqualTo("Fensterplatz");
        assertThat(route.cost()).isNull();
        assertThat(route.createdAt()).isNull();
    }

    @Test
    void withDetailsKeepsIdentity() {
        UUID id = UUID.randomUUID();
        Route original = new Route(id, TRIP, TravelMode.CAR, RoutePlace.named("A", null),
                RoutePlace.named("B", null), DEPARTURE, ARRIVAL, null, null, null, null, null, null, null,
                OffsetDateTime.parse("2027-06-01T10:00:00Z").toInstant());

        Route changed = original.withDetails(TravelMode.TRAIN, RoutePlace.named("A Hbf", null),
                RoutePlace.named("B Hbf", null), DEPARTURE.plusHours(1), ARRIVAL, "ICE 607", null, "12", null,
                null, null, null, null);

        assertThat(changed.id()).isEqualTo(id);
        assertThat(changed.tripId()).isEqualTo(TRIP);
        assertThat(changed.createdAt()).isEqualTo(original.createdAt());
        assertThat(changed.mode()).isEqualTo(TravelMode.TRAIN);
        assertThat(changed.number()).isEqualTo("ICE 607");
        assertThat(changed.seat()).isEqualTo("12");
        assertThat(original.number()).isNull();
    }

    @Test
    void travelModesHaveGermanLabels() {
        assertThat(TravelMode.CAR.label()).isEqualTo("Auto");
        assertThat(TravelMode.TRAIN.label()).isEqualTo("Zug");
        assertThat(TravelMode.FLIGHT.label()).isEqualTo("Flugzeug");
        assertThat(TravelMode.FERRY.label()).isEqualTo("Schiff");
        assertThat(TravelMode.OTHER.label()).isEqualTo("Sonstiges");
        assertThat(TravelMode.FLIGHT.usesAirportCodes()).isTrue();
        assertThat(TravelMode.FERRY.usesAirportCodes()).isFalse();
    }

    private static Route route(TravelMode mode, RoutePlace from, RoutePlace to,
                               OffsetDateTime departure, OffsetDateTime arrival) {
        return new Route(UUID.randomUUID(), TRIP, mode, from, to, departure, arrival, null, null, null, null,
                null, null, null, null);
    }
}
