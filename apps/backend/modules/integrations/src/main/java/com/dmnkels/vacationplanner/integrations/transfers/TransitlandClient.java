package com.dmnkels.vacationplanner.integrations.transfers;

import com.dmnkels.vacationplanner.integrations.restaurants.Geo;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Haltestellen und Abfahrten der Transitland-REST-API (ADR-0015), kostenloser Tarif mit Schlüssel. Die Verbindungssuche
 * von Transitland gilt nur für die USA; Direktfahrten setzt {@link DirectRideService} aus den Abfahrten zusammen.
 */
@Component
public class TransitlandClient {

    /** Haltestelle mit den Linien, die dort halten. */
    record Stop(long id, String name, double lat, double lon, Set<Long> routes) {
    }

    /**
     * Halt einer Fahrt. Zeiten in Sekunden ab Beginn des Betriebstags (nach Mitternacht über 24 h).
     *
     * @param serviceDate Betriebstag des Fahrplans; weicht vom gefragten Tag ab, wenn dessen Fahrplan fehlt
     */
    record Call(long trip, long route, int routeType, String line, String headsign, LocalDate serviceDate,
                Integer arrival, Integer departure, boolean pickup, boolean dropOff) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Answer(List<RawStop> stops) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RawStop(long id, @JsonProperty("stop_name") String name, @JsonProperty("location_type") Integer locationType, Geometry geometry,
                   @JsonProperty("route_stops") List<RouteStop> routeStops, List<Departure> departures) {
    }

    /** GeoJSON: Länge vor Breite. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Geometry(List<Double> coordinates) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteStop(Route route) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Route(long id, @JsonProperty("route_short_name") String shortName, @JsonProperty("route_long_name") String longName,
                 @JsonProperty("route_type") Integer type) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Trip(long id, @JsonProperty("trip_headsign") String headsign, Route route) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Departure(@JsonProperty("service_date") String serviceDate, @JsonProperty("arrival_time") String arrival,
                     @JsonProperty("departure_time") String departure, @JsonProperty("stop_headsign") String stopHeadsign,
                     @JsonProperty("pickup_type") Integer pickupType, @JsonProperty("drop_off_type") Integer dropOffType, Trip trip) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TripAnswer(List<TripDetail> trips) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TripDetail(@JsonProperty("stop_times") List<StopTime> stopTimes) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record StopTime(@JsonProperty("arrival_time") String arrival, @JsonProperty("departure_time") String departure, RawStop stop) {
    }

    private final RestClient rest;
    private final String key;
    private final String userAgent;

    @Autowired
    public TransitlandClient(@Value("${app.transit.url:https://transit.land/api/v2/rest}") String url,
                             @Value("${app.transit.key:}") String key,
                             @Value("${app.integrations.user-agent:vacation-planner/0.1 (github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this(RestClient.builder().baseUrl(url).requestFactory(factory()), key, userAgent);
    }

    TransitlandClient(RestClient.Builder rest, String key, String userAgent) {
        this.rest = rest.build();
        this.key = key == null ? "" : key.trim();
        this.userAgent = userAgent;
    }

    boolean configured() {
        return !key.isEmpty();
    }

    /** Haltestellen im Umkreis mit ihren Linien, nächste zuerst. */
    List<Stop> stops(double lat, double lon, int radius) {
        // Drei Nachkommastellen (rund 100 m): Die genaue Adresse der Unterkunft oder von zu Hause geht niemanden etwas an.
        Answer answer = rest.get().uri(uri -> uri.path("/stops")
                        .queryParam("lat", rounded(lat)).queryParam("lon", rounded(lon)).queryParam("radius", radius)
                        .queryParam("include_routes", true).queryParam("limit", 300).build())
                .header("apikey", key).header(HttpHeaders.USER_AGENT, userAgent).retrieve().body(Answer.class);
        List<Stop> out = new ArrayList<>();
        for (RawStop s : stopsOf(answer)) {
            if (s.geometry() == null || s.geometry().coordinates() == null || s.geometry().coordinates().size() < 2
                    || s.locationType() != null && s.locationType() != 0 || s.routeStops() == null || s.routeStops().isEmpty()) {
                continue;
            }
            out.add(new Stop(s.id(), s.name(), s.geometry().coordinates().get(1), s.geometry().coordinates().get(0),
                    s.routeStops().stream().map(r -> r.route().id()).collect(Collectors.toSet())));
        }
        out.sort(Comparator.comparingInt(s -> Geo.distanceMeters(lat, lon, s.lat(), s.lon())));
        return out;
    }

    /** Halte an einer Haltestelle zwischen zwei Zeiten des Betriebstags, auch solche nur zum Aussteigen. */
    List<Call> calls(long stop, LocalDate day, int from, int to) {
        Answer answer = rest.get().uri(uri -> uri.path("/stops/" + stop + "/departures")
                        .queryParam("service_date", day).queryParam("start_time", clock(from)).queryParam("end_time", clock(to))
                        .queryParam("limit", 1000).build())
                .header("apikey", key).header(HttpHeaders.USER_AGENT, userAgent).retrieve().body(Answer.class);
        List<Call> out = new ArrayList<>();
        for (RawStop s : stopsOf(answer)) {
            for (Departure d : s.departures() == null ? List.<Departure>of() : s.departures()) {
                if (d.trip() == null || d.trip().route() == null || d.serviceDate() == null) {
                    continue;
                }
                Route r = d.trip().route();
                out.add(new Call(d.trip().id(), r.id(), r.type() == null ? -1 : r.type(), first(r.shortName(), r.longName()),
                        first(d.stopHeadsign(), d.trip().headsign()), LocalDate.parse(d.serviceDate().substring(0, 10)),
                        seconds(d.arrival()), seconds(d.departure()), !Integer.valueOf(1).equals(d.pickupType()),
                        !Integer.valueOf(1).equals(d.dropOffType())));
            }
        }
        return out;
    }

    /** Fahrzeit in Sekunden zwischen zwei Haltestellen einer Fahrt; {@code null}, wenn sie dort nicht nacheinander hält. */
    Integer rideSeconds(long route, long trip, long from, long to) {
        TripAnswer answer = rest.get().uri("/routes/{route}/trips/{trip}", route, trip)
                .header("apikey", key).header(HttpHeaders.USER_AGENT, userAgent).retrieve().body(TripAnswer.class);
        if (answer == null || answer.trips() == null || answer.trips().isEmpty() || answer.trips().getFirst().stopTimes() == null) {
            return null;
        }
        Integer start = null;
        for (StopTime t : answer.trips().getFirst().stopTimes()) {
            if (t.stop() == null) {
                continue;
            }
            if (t.stop().id() == from) {
                start = seconds(t.departure());
            } else if (t.stop().id() == to && start != null && seconds(t.arrival()) != null) {
                return seconds(t.arrival()) - start;
            }
        }
        return null;
    }

    private static List<RawStop> stopsOf(Answer answer) {
        if (answer == null || answer.stops() == null) {
            throw new IllegalStateException("Transitland-Antwort ohne Haltestellen");
        }
        return answer.stops();
    }

    private static double rounded(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    static String clock(int seconds) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    static Integer seconds(String time) {
        if (time == null || !time.matches("\\d{1,2}:\\d{2}:\\d{2}")) {
            return null;
        }
        String[] p = time.split(":");
        return Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + Integer.parseInt(p[2]);
    }

    private static String first(String a, String b) {
        return a != null && !a.isBlank() ? a.trim() : b == null ? "" : b.trim();
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }
}
