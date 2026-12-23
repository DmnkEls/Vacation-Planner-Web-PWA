package com.dmnkels.vacationplanner.integrations.transfers;

import com.dmnkels.vacationplanner.integrations.transfers.DirectRides.Ride;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Antworten nach dem Schema der Transitland-REST-API nachgebaut (kein echter Abruf, Orte und Linien erfunden). */
class DirectRideServiceTest {

    private static final double[] AIRPORT = {39.550, 2.730};
    private static final double[] STAY = {39.500, 2.750};
    private static final String STOPS_AIRPORT = stops(stop(1, "Flughafen, Halt B", 39.551, 2.731, 25, 99));
    private static final String STOPS_STAY = stops(stop(2, "Carrer del Mar", 39.503, 2.750, 25), stop(3, "Hafen", 39.502, 2.751, 7));

    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://transit.test");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
    private int limit = 100;

    private DirectRideService service(String key) {
        TransitQuota quota = new TransitQuota(null) {
            private int used;

            @Override
            public boolean tryUse(String month, int max) {
                return used++ < max;
            }
        };
        return new DirectRideService(new TransitlandClient(builder, key, "test"), quota, limit,
                Clock.fixed(Instant.parse("2027-04-20T10:00:00Z"), ZoneOffset.UTC));
    }

    private static String stop(long id, String name, double lat, double lon, long... routes) {
        StringBuilder r = new StringBuilder();
        for (long x : routes) {
            r.append(r.isEmpty() ? "" : ",").append("{\"route\":{\"id\":").append(x).append(",\"route_short_name\":\"").append(x).append("\",\"route_type\":3}}");
        }
        return "{\"id\":" + id + ",\"stop_name\":\"" + name + "\",\"location_type\":0,\"geometry\":{\"type\":\"Point\",\"coordinates\":["
                + lon + "," + lat + "]},\"route_stops\":[" + r + "]}";
    }

    /** Gleis einer Station: Transitland nennt die Station als Elternteil. */
    private static String platform(long id, long station, String stationName, double lat, double lon, long... routes) {
        return stop(id, "Gleis " + id, lat, lon, routes).replaceFirst("\\{", "{\"parent\":{\"id\":" + station + ",\"stop_name\":\"" + stationName + "\"},");
    }

    private static String trip(String... stopArrivalDeparture) {
        StringBuilder out = new StringBuilder();
        for (String x : stopArrivalDeparture) {
            String[] p = x.split(" ");
            out.append(out.isEmpty() ? "" : ",").append("{\"stop\":{\"id\":").append(p[0]).append("},\"arrival_time\":\"").append(p[1])
                    .append("\",\"departure_time\":\"").append(p[p.length - 1]).append("\"}");
        }
        return "{\"trips\":[{\"stop_times\":[" + out + "]}]}";
    }

    private static String stops(String... stops) {
        return "{\"stops\":[" + String.join(",", stops) + "]}";
    }

    private static String call(long trip, String day, String arrival, String departure) {
        return "{\"service_date\":\"" + day + "\",\"arrival_time\":\"" + arrival + "\",\"departure_time\":\"" + departure
                + "\",\"pickup_type\":0,\"drop_off_type\":0,\"trip\":{\"id\":" + trip
                + ",\"trip_headsign\":\"Strand\",\"route\":{\"id\":25,\"route_short_name\":\"25\",\"route_type\":3}}}";
    }

    private static String calls(String... calls) {
        return "{\"stops\":[{\"id\":0,\"departures\":[" + String.join(",", calls) + "]}]}";
    }

    private void expect(String part, String body) {
        server.expect(ExpectedCount.once(), requestTo(containsString(part))).andExpect(header("apikey", "geheim"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private DirectRides out(DirectRideService service, String at) {
        return service.find(AIRPORT[0], AIRPORT[1], STAY[0], STAY[1], LocalDateTime.parse(at), false, true);
    }

    @Test
    void hinwegListetDirekteFahrtenMitFussweg() {
        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops/1/departures?service_date=2027-05-14&start_time=09:20:00&end_time=13:20:00",
                calls(call(100, "2027-05-14", "09:32:00", "09:32:00"), call(101, "2027-05-14", "10:02:00", "10:02:00"),
                        call(102, "2027-05-14", "10:10:00", "10:10:00")));
        // 102 hält hier nicht: Das zeigt erst der Fahrplan der Fahrt
        expect("/routes/25/trips/102", trip("1 10:10:00", "9 10:40:00"));
        expect("/stops/2/departures", calls(call(100, "2027-05-14", "10:08:00", "10:08:00"), call(101, "2027-05-14", "10:38:00", "10:38:00")));

        DirectRideService service = service("geheim");
        DirectRides found = out(service, "2027-05-14T09:20");

        assertThat(found.status()).isEqualTo("OK");
        assertThat(found.comparedDay()).isNull();
        assertThat(found.rides()).extracting(Ride::boardAt).containsExactly(LocalDateTime.parse("2027-05-14T09:32"), LocalDateTime.parse("2027-05-14T10:02"));
        Ride first = found.rides().getFirst();
        assertThat(first.mode()).isEqualTo("BUS");
        assertThat(first.line()).isEqualTo("25");
        assertThat(first.headsign()).isEqualTo("Strand");
        assertThat(first.boardStop()).isEqualTo("Flughafen, Halt B");
        assertThat(first.leaveAt()).isEqualTo(first.boardAt());
        assertThat(first.walkMinutes()).isBetween(5, 7); // rund 330 m Luftlinie
        assertThat(first.arriveAt()).isEqualTo(first.alightAt().plusMinutes(first.walkMinutes()));
        assertThat(out(service, "2027-05-14T09:20")).isSameAs(found); // zweiter Aufruf aus dem Zwischenspeicher
        server.verify();
    }

    @Test
    void rueckwegNenntDieSpaetesteFahrtZuerst() {
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        expect("/stops/2/departures?service_date=2027-05-21&start_time=12:10:00&end_time=18:10:00",
                calls(call(200, "2027-05-21", "16:58:00", "16:58:00"), call(201, "2027-05-21", "17:28:00", "17:28:00"), call(202, "2027-05-21", "17:58:00", "17:58:00")));
        expect("/stops/1/departures?service_date=2027-05-21&start_time=14:10:00&end_time=18:10:00",
                calls(call(200, "2027-05-21", "17:34:00", "17:34:00"), call(201, "2027-05-21", "18:04:00", "18:04:00")));

        expect("/routes/25/trips/202", trip("2 17:58:00", "1 18:34:00")); // kommt zu spät an

        DirectRides found = service("geheim").find(STAY[0], STAY[1], AIRPORT[0], AIRPORT[1], LocalDateTime.parse("2027-05-21T18:10"), true, true);

        assertThat(found.rides()).extracting(Ride::alightAt).containsExactly(LocalDateTime.parse("2027-05-21T18:04"), LocalDateTime.parse("2027-05-21T17:34"));
        Ride last = found.rides().getFirst();
        assertThat(last.leaveAt()).isEqualTo(last.boardAt().minusMinutes(last.walkMinutes()));
        assertThat(last.arriveAt()).isEqualTo(last.alightAt());
        server.verify();
    }

    @Test
    void fehlenderFahrplanZeigtDenVergleichstag() {
        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops/1/departures", calls(call(100, "2027-04-23", "09:32:00", "09:32:00")));
        expect("/stops/2/departures", calls(call(100, "2027-04-23", "10:08:00", "10:08:00")));

        DirectRides found = out(service("geheim"), "2027-05-14T09:20");

        assertThat(found.comparedDay()).isEqualTo(LocalDate.of(2027, 4, 23));
        assertThat(found.rides().getFirst().boardAt()).isEqualTo(LocalDateTime.parse("2027-05-14T09:32"));
    }

    @Test
    void nachMitternachtZaehltAuchDerVortag() {
        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops/1/departures?service_date=2027-05-13&start_time=24:25:00", calls(call(100, "2027-05-13", "24:40:00", "24:40:00")));
        expect("/stops/2/departures?service_date=2027-05-13", calls(call(100, "2027-05-13", "25:10:00", "25:10:00")));
        expect("/stops/1/departures?service_date=2027-05-14&start_time=00:25:00", calls());
        expect("/stops/2/departures?service_date=2027-05-14", calls());

        DirectRides found = out(service("geheim"), "2027-05-14T00:25");

        assertThat(found.rides()).singleElement().satisfies(r -> {
            assertThat(r.boardAt()).isEqualTo(LocalDateTime.parse("2027-05-14T00:40"));
            assertThat(r.alightAt()).isEqualTo(LocalDateTime.parse("2027-05-14T01:10"));
        });
        server.verify();
    }

    @Test
    void taktfahrtenMitGleicherKennungBleibenGetrennt() {
        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops/1/departures", calls(call(100, "2027-05-14", "09:30:00", "09:30:00"), call(100, "2027-05-14", "09:50:00", "09:50:00")));
        expect("/stops/2/departures", calls(call(100, "2027-05-14", "10:00:00", "10:00:00"), call(100, "2027-05-14", "10:20:00", "10:20:00")));
        // Fahrplan der Fahrt: 30 Minuten zwischen den Haltestellen
        expect("/routes/25/trips/100", trip("1 06:00:00", "2 06:30:00"));

        assertThat(out(service("geheim"), "2027-05-14T09:20").rides()).extracting(Ride::alightAt)
                .containsExactly(LocalDateTime.parse("2027-05-14T10:00"), LocalDateTime.parse("2027-05-14T10:20"));
    }

    @Test
    void endhaltStehtNurImFahrplanDerFahrt() {
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        // Beide Fahrten haben dieselbe Haltefolge; der Flughafen als letzter Halt fehlt in seiner Abfahrtsliste
        expect("/stops/2/departures", calls(call(300, "2027-05-21", "17:00:00", "17:00:00"), call(301, "2027-05-21", "17:20:30", "17:20:30"))
                .replace("\"trip_headsign\"", "\"stop_pattern_id\":7,\"trip_headsign\""));
        expect("/stops/1/departures", calls());
        expect("/routes/25/trips/301", trip("8 17:10:00", "2 17:20:30", "1 17:50:10"));
        expect("/routes/25/trips/300", trip("8 16:50:00", "2 17:00:00", "1 17:34:00")); // nachgeprüft: braucht länger als 301

        DirectRides found = service("geheim").find(STAY[0], STAY[1], AIRPORT[0], AIRPORT[1], LocalDateTime.parse("2027-05-21T18:10"), true, true);

        // Abfahrt abgerundet, Ankunft aufgerundet
        assertThat(found.rides()).extracting(Ride::boardAt).containsExactly(LocalDateTime.parse("2027-05-21T17:20"), LocalDateTime.parse("2027-05-21T17:00"));
        assertThat(found.rides()).extracting(Ride::alightAt).containsExactly(LocalDateTime.parse("2027-05-21T17:51"), LocalDateTime.parse("2027-05-21T17:34"));
        server.verify();
    }

    @Test
    void eineAbfrageLiefertAlleGleiseDerStation() {
        expect("/stops?lat=39.55&", stops(platform(11, 10, "Flughafen Bahnhof", 39.575, 2.731, 25), platform(12, 10, "Flughafen Bahnhof", 39.575, 2.731, 25),
                stop(13, "Rathaus", 39.570, 2.731, 25))); // 2 km weg: zählt nur mit Flughafen im Namen
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops/11/departures", "{\"stops\":[{\"id\":11,\"departures\":[],\"parent\":{\"id\":10,\"children\":["
                + "{\"id\":11,\"departures\":[]},{\"id\":12,\"stop_name\":\"Gleis 12\",\"geometry\":{\"coordinates\":[2.731,39.575]},\"departures\":["
                + call(100, "2027-05-14", "09:32:00", "09:32:00") + "]}]}}]}");
        expect("/stops/2/departures", calls(call(100, "2027-05-14", "10:08:00", "10:08:00")));

        assertThat(out(service("geheim"), "2027-05-14T09:20").rides()).singleElement()
                .satisfies(r -> assertThat(r.boardStop()).isEqualTo("Gleis 12"));
        server.verify();
    }

    @Test
    void dieselbeFahrtAusZweiQuellenNurEinmalUndOhneFernbusse() {
        String flixbus = stop(5, "Flughafen P36", 39.551, 2.731, 77).replace("\"route_short_name\"", "\"agency\":{\"agency_name\":\"FlixBus-de\"},\"route_short_name\"");
        expect("/stops?lat=39.55&", stops(stop(1, "547-Aeroport (40128)", 39.551, 2.731, 25), stop(4, "Aeroport", 39.551, 2.731, 26), flixbus));
        expect("/stops?lat=39.5&", stops(stop(2, "Carrer del Mar", 39.503, 2.750, 25, 26, 77)));
        expect("/stops/1/departures", calls(call(100, "2027-05-14", "09:32:00", "09:32:00")));
        // zweite Quelle: derselbe Bus, dazu einer aus einem abgelaufenen Fahrplan
        expect("/stops/4/departures", calls(call(400, "2027-05-14", "09:32:00", "09:32:00"), call(401, "2027-04-23", "09:25:00", "09:25:00"))
                .replace("\"id\":25", "\"id\":26"));
        expect("/stops/2/departures", calls(call(100, "2027-05-14", "10:08:00", "10:08:00"), call(400, "2027-05-14", "10:08:00", "10:08:00"),
                call(401, "2027-04-23", "10:01:00", "10:01:00")));

        DirectRides found = out(service("geheim"), "2027-05-14T09:20");

        assertThat(found.comparedDay()).isNull();
        assertThat(found.rides()).singleElement().satisfies(r -> assertThat(r.boardAt()).isEqualTo(LocalDateTime.parse("2027-05-14T09:32")));
        server.verify();
    }

    @Test
    void namenOhneNummernUndKuerzel() {
        assertThat(TransitlandClient.displayName("547-Aeroport - Arribades")).isEqualTo("Aeroport - Arribades");
        assertThat(TransitlandClient.displayName("Aeroport - Sortides (40128)")).isEqualTo("Aeroport - Sortides");
        assertThat(TransitlandClient.displayName("Aéroport CDG 1 (Terminal 3) - RER")).isEqualTo("Aéroport CDG 1 (Terminal 3) - RER");
        assertThat(TransitlandClient.headsign("KARI")).isEmpty();
        assertThat(TransitlandClient.headsign("Strand")).isEqualTo("Strand");
        assertThat(TransitlandClient.isAirport("Aéroport CDG")).isTrue();
        assertThat(TransitlandClient.isAirport("Oslo lufthavn stasjon")).isTrue();
        assertThat(TransitlandClient.isAirport("Rot. Encarnação")).isFalse();
    }

    @Test
    void ohneGemeinsameLinieOderFahrt() {
        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        expect("/stops?lat=39.5&", stops(stop(3, "Hafen", 39.502, 2.751, 7)));
        assertThat(out(service("geheim"), "2027-05-14T09:20").status()).isEqualTo("NO_LINE");
        server.verify();
        server.reset();

        expect("/stops?lat=39.55&", STOPS_AIRPORT);
        expect("/stops?lat=39.5&", STOPS_STAY);
        expect("/stops/1/departures", calls());
        expect("/stops/2/departures", calls(call(100, "2027-05-14", "10:08:00", "10:08:00")));
        assertThat(out(service("geheim"), "2027-05-14T09:20").status()).isEqualTo("NONE_IN_WINDOW");
    }

    @Test
    void ohneSchluesselKontingentOderDienstNichtVerfuegbar() {
        assertThat(out(service(" "), "2027-05-14T09:20").status()).isEqualTo("UNAVAILABLE");
        server.verify(); // keine Abfrage

        limit = 0;
        assertThat(out(service("geheim"), "2027-05-14T09:20").status()).isEqualTo("UNAVAILABLE");
        server.verify();

        limit = 100;
        server.expect(requestTo(containsString("/stops"))).andRespond(withServerError());
        assertThat(out(service("geheim"), "2027-05-14T09:20").status()).isEqualTo("UNAVAILABLE");
    }
}
