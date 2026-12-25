package com.dmnkels.vacationplanner.integrations.bookings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/**
 * Ort und Koordinaten zu einer Adresse aus einer Buchung (#114) – über Photon (OpenStreetMap, komoot), kostenlos und
 * ohne Schlüssel, wie die Ortssuche im Formular. Klappt es nicht, bleibt die Unterkunft ohne Koordinaten.
 */
@Component
public class PlaceLookup {

    private static final Logger log = LoggerFactory.getLogger(PlaceLookup.class);

    /** Ein gefundener Ort: {@code name} wie „Carvoeiro, Portugal“. */
    public record Place(String name, BigDecimal latitude, BigDecimal longitude) {
    }

    private final URI base;
    private final String userAgent;
    private final RestClient client;
    private final ObjectMapper json;

    public PlaceLookup(@Value("${app.integrations.photon.base-url:https://photon.komoot.io}") String baseUrl,
                       @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent,
                       ObjectMapper json) {
        this.base = URI.create(baseUrl);
        this.userAgent = userAgent;
        this.json = json;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    /** Erster Treffer zur Adresse; leer, wenn nichts gefunden oder der Dienst nicht erreichbar ist. */
    public Optional<Place> find(String address) {
        if (address == null || address.isBlank()) {
            return Optional.empty();
        }
        try {
            URI uri = UriComponentsBuilder.fromUri(base).path("/api/")
                    .queryParam("q", address.trim())
                    .queryParam("limit", 1)
                    .queryParam("lang", "de")
                    .encode().build().toUri();
            String body = client.get().uri(uri).header(HttpHeaders.USER_AGENT, userAgent).retrieve().body(String.class);
            return parse(json, body);
        } catch (RuntimeException e) {
            log.info("[bookings] Ortssuche nicht möglich: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    static Optional<Place> parse(ObjectMapper json, String body) {
        if (body == null || body.isBlank()) {
            return Optional.empty();
        }
        JsonNode feature = json.readTree(body).path("features").path(0);
        JsonNode coordinates = feature.path("geometry").path("coordinates");
        if (!coordinates.isArray() || coordinates.size() < 2) {
            return Optional.empty();
        }
        JsonNode p = feature.path("properties");
        String town = first(p, "city", "town", "village", "district", "state");
        String country = first(p, "country");
        String name = town == null ? country : country == null ? town : town + ", " + country;
        if (name == null) {
            return Optional.empty();
        }
        return Optional.of(new Place(name, round(coordinates.path(1).asDouble()), round(coordinates.path(0).asDouble())));
    }

    private static String first(JsonNode node, String... names) {
        for (String n : names) {
            String v = node.path(n).asString("");
            if (!v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private static BigDecimal round(double value) {
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }
}
