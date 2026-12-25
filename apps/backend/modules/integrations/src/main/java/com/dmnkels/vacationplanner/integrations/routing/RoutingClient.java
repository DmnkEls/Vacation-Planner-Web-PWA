package com.dmnkels.vacationplanner.integrations.routing;

import com.dmnkels.vacationplanner.integrations.routing.DrivingRoute.RoutePoint;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Straßenrouten von OSRM (Demo-Server) und Valhalla (FOSSGIS), beide ohne Schlüssel (ADR-0015). Wirft, wenn der
 * Dienst nicht antwortet, keine Route kennt oder Unlesbares liefert; Ausweichen und Speichern macht {@link RoutingService}.
 */
@Component
public class RoutingClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OsrmAnswer(String code, List<OsrmRoute> routes) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OsrmRoute(double distance, double duration, OsrmGeometry geometry) {
    }

    /** GeoJSON: Länge vor Breite. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record OsrmGeometry(List<List<Double>> coordinates) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ValhallaAnswer(ValhallaTrip trip) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ValhallaTrip(List<ValhallaLeg> legs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ValhallaLeg(ValhallaSummary summary, String shape) {
    }

    /** Länge in Kilometern, Zeit in Sekunden. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ValhallaSummary(double length, double time) {
    }

    /** Mehr Punkte braucht die Karte nicht; Valhalla liefert den Verlauf ungekürzt (Tausende bei langen Fahrten). */
    static final int MAX_POINTS = 400;

    private final RestClient osrm;
    private final RestClient valhalla;
    private final String userAgent;

    @Autowired
    public RoutingClient(
            @Value("${app.integrations.osrm.base-url:https://router.project-osrm.org}") String osrmUrl,
            @Value("${app.integrations.valhalla.base-url:https://valhalla1.openstreetmap.de}") String valhallaUrl,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this(RestClient.builder().baseUrl(osrmUrl).requestFactory(factory()),
                RestClient.builder().baseUrl(valhallaUrl).requestFactory(factory()), userAgent);
    }

    RoutingClient(RestClient.Builder osrm, RestClient.Builder valhalla, String userAgent) {
        this.osrm = osrm.build();
        this.valhalla = valhalla.build();
        this.userAgent = userAgent;
    }

    DrivingRoute osrm(RoutePoint from, RoutePoint to) {
        String path = String.format(Locale.ROOT, "/route/v1/driving/%.4f,%.4f;%.4f,%.4f", from.lon(), from.lat(), to.lon(), to.lat());
        OsrmAnswer answer = osrm.get()
                .uri(uri -> uri.path(path).queryParam("overview", "simplified").queryParam("geometries", "geojson").build())
                .header(HttpHeaders.USER_AGENT, userAgent)
                .retrieve()
                .body(OsrmAnswer.class);
        if (answer == null || !"Ok".equals(answer.code()) || answer.routes() == null || answer.routes().isEmpty()
                || answer.routes().getFirst().geometry() == null) {
            throw new IllegalStateException("OSRM ohne Route");
        }
        OsrmRoute route = answer.routes().getFirst();
        List<RoutePoint> line = route.geometry().coordinates().stream().map(c -> new RoutePoint(c.get(1), c.get(0))).toList();
        return result(route.distance(), route.duration(), "OSRM", line);
    }

    DrivingRoute valhalla(RoutePoint from, RoutePoint to) {
        String json = String.format(Locale.ROOT, "{\"locations\":[{\"lat\":%.4f,\"lon\":%.4f},{\"lat\":%.4f,\"lon\":%.4f}],"
                + "\"costing\":\"auto\",\"units\":\"kilometers\",\"directions_type\":\"none\"}", from.lat(), from.lon(), to.lat(), to.lon());
        ValhallaAnswer answer = valhalla.get()
                .uri(uri -> uri.path("/route").queryParam("json", "{json}").build(json))
                .header(HttpHeaders.USER_AGENT, userAgent)
                .retrieve()
                .body(ValhallaAnswer.class);
        if (answer == null || answer.trip() == null || answer.trip().legs() == null || answer.trip().legs().isEmpty()) {
            throw new IllegalStateException("Valhalla ohne Route");
        }
        ValhallaLeg leg = answer.trip().legs().getFirst();
        return result(leg.summary().length() * 1000, leg.summary().time(), "VALHALLA", thin(decode(leg.shape())));
    }

    private static DrivingRoute result(double meters, double seconds, String source, List<RoutePoint> line) {
        if (line.size() < 2) {
            throw new IllegalStateException(source + " ohne Verlauf");
        }
        return new DrivingRoute((int) Math.round(meters), (int) Math.max(1, Math.round(seconds / 60)), source, line);
    }

    /** Kodierter Linienzug mit sechs Nachkommastellen (Valhalla). */
    static List<RoutePoint> decode(String shape) {
        List<RoutePoint> out = new ArrayList<>();
        int[] pos = {0};
        long lat = 0;
        long lon = 0;
        while (pos[0] < shape.length()) {
            lat += next(shape, pos);
            lon += next(shape, pos);
            out.add(new RoutePoint(lat / 1e6, lon / 1e6));
        }
        return out;
    }

    private static long next(String shape, int[] pos) {
        long value = 0;
        int shift = 0;
        int chunk;
        do {
            chunk = shape.charAt(pos[0]++) - 63;
            value |= (long) (chunk & 0x1f) << shift;
            shift += 5;
        } while (chunk >= 0x20);
        return (value & 1) == 1 ? ~(value >> 1) : value >> 1;
    }

    static List<RoutePoint> thin(List<RoutePoint> line) {
        if (line.size() <= MAX_POINTS) {
            return line;
        }
        List<RoutePoint> out = new ArrayList<>(MAX_POINTS);
        for (int i = 0; i < MAX_POINTS; i++) {
            out.add(line.get((int) ((long) i * (line.size() - 1) / (MAX_POINTS - 1))));
        }
        return out;
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(6));
        return factory;
    }
}
