package com.dmnkels.vacationplanner.integrations.restaurants;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

/**
 * Overpass-Aufruf (ADR-0015): nur vom Backend, mit eigenem User-Agent, mit Zeitlimit und höchstens einem
 * Ausweich-Server. Die Abfrage läuft als POST, weil sie länger als eine URL verträgt. Overpass ist für gelegentliche
 * Abrufe gedacht – der Aufrufer ({@link RestaurantService}) stellt jede Anfrage höchstens einmal pro Tag.
 */
@Component
public class HttpOverpassClient implements OverpassClient {

    private static final Logger log = LoggerFactory.getLogger(HttpOverpassClient.class);
    /** Speisebetriebe im Umkreis; {@code out center} liefert auch für Flächen (Ways, Relationen) einen Mittelpunkt. */
    static final String QUERY = "[out:json][timeout:60];nwr[\"amenity\"~\"^(restaurant|fast_food|cafe)$\"](around:%d,%.6f,%.6f);out center;";

    private final URI primary;
    private final URI fallback;
    private final String userAgent;
    private final RestClient client;

    @Autowired
    public HttpOverpassClient(
            @Value("${app.integrations.overpass.base-url:https://overpass-api.de/api/interpreter}") String baseUrl,
            @Value("${app.integrations.overpass.fallback-url:}") String fallbackUrl,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this(URI.create(baseUrl), fallbackUrl == null || fallbackUrl.isBlank() ? null : URI.create(fallbackUrl), userAgent,
                RestClient.builder().requestFactory(factory()));
    }

    HttpOverpassClient(URI primary, URI fallback, String userAgent, RestClient.Builder builder) {
        this.primary = primary;
        this.fallback = fallback;
        this.userAgent = userAgent;
        this.client = builder.build();
    }

    /** Die öffentliche Instanz braucht für einen Umkreis oft 30–60 s; deshalb großzügig, aber endlich. */
    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(90));
        return factory;
    }

    /** Nur für Tests: ist eine Ausweich-Instanz konfiguriert? */
    boolean hasFallback() {
        return fallback != null;
    }

    @Override
    public String fetchFood(double lat, double lon, int radiusM) {
        return fetch(String.format(Locale.ROOT, QUERY, radiusM, lat, lon));
    }

    @Override
    public String fetchSights(double lat, double lon, int radiusM) {
        return fetch(String.format(Locale.ROOT, Sights.QUERY, radiusM, lat, lon));
    }

    @Override
    public String fetchCountry(double lat, double lon) {
        return fetch(String.format(Locale.ROOT,
                "[out:json][timeout:25];is_in(%.6f,%.6f)->.a;area.a[\"admin_level\"=\"2\"][\"ISO3166-1\"];out tags;", lat, lon));
    }

    private String fetch(String query) {
        try {
            return execute(primary, query);
        } catch (RuntimeException e) {
            if (fallback == null) {
                throw e;
            }
            log.warn("[overpass] Haupt-Instanz {} nicht erreichbar ({}), Versuch über Ausweich-Instanz", primary, e.getMessage());
            return execute(fallback, query);
        }
    }

    private String execute(URI endpoint, String query) {
        return client.post()
                .uri(endpoint)
                .header(HttpHeaders.USER_AGENT, userAgent)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("data=" + URLEncoder.encode(query, StandardCharsets.UTF_8))
                .retrieve()
                .body(String.class);
    }
}
