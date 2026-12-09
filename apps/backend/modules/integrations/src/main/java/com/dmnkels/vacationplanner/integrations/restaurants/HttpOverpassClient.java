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
import java.time.Instant;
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

    /**
     * Haupt-Instanz; ist sie ausgelastet (429, 502–504), nach kurzer Pause noch einmal – so bittet der Server darum –,
     * danach einmal die Ausweich-Instanz. Läuft im Hintergrund, die Pause hält keine Anfrage der App auf.
     */
    private String fetch(String query) {
        try {
            String body = fetchWithRetry(query);
            com.dmnkels.vacationplanner.integrations.Outages.ok("Overpass");
            return body;
        } catch (RuntimeException e) {
            com.dmnkels.vacationplanner.integrations.Outages.failed("Overpass", e);
            throw e;
        }
    }

    /** Nach einem Überlastungsfehler der Haupt-Instanz zuerst die Ausweich-Instanz versuchen, bis zu dieser Zeit. */
    static final Duration PRIMARY_SKIP = Duration.ofMinutes(10);
    private volatile Instant primarySkipUntil = Instant.MIN;

    private String fetchWithRetry(String query) {
        if (fallback != null && Instant.now().isBefore(primarySkipUntil)) {
            try {
                return execute(fallback, query);
            } catch (RuntimeException e) {
                log.warn("[overpass] Ausweich-Instanz zuerst fehlgeschlagen ({}), Haupt-Instanz wieder versucht", e.getMessage());
            }
        }
        try {
            return execute(primary, query);
        } catch (RuntimeException first) {
            RuntimeException last = first;
            if (busy(first)) {
                primarySkipUntil = Instant.now().plus(PRIMARY_SKIP);
                pause(backoff);
                try {
                    return execute(primary, query);
                } catch (RuntimeException second) {
                    last = second;
                }
            }
            if (fallback == null) {
                throw last;
            }
            log.warn("[overpass] Haupt-Instanz {} nicht erreichbar ({}), Versuch über Ausweich-Instanz", primary, last.getMessage());
            return execute(fallback, query);
        }
    }

    static final Duration BACKOFF = Duration.ofSeconds(5);
    /** Nur für Tests änderbar. */
    Duration backoff = BACKOFF;

    /** Überlastet statt kaputt: lohnt einen zweiten Versuch. */
    static boolean busy(RuntimeException e) {
        if (e instanceof org.springframework.web.client.HttpStatusCodeException status) {
            int code = status.getStatusCode().value();
            return code == 429 || code == 502 || code == 503 || code == 504;
        }
        return e instanceof org.springframework.web.client.ResourceAccessException
                || e instanceof org.springframework.web.client.RestClientException;
    }

    private static void pause(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String execute(URI endpoint, String query) {
        String body = client.post()
                .uri(endpoint)
                .header(HttpHeaders.USER_AGENT, userAgent)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("data=" + URLEncoder.encode(query, StandardCharsets.UTF_8))
                .retrieve()
                .body(String.class);
        // Manche Spiegel antworten bei eigenen Fehlern mit 200 und einer HTML-Seite (z. B. „runtime error: open64 …“).
        // Das ist ein Ausfall wie 502, damit der nächste Server drankommt.
        if (body == null || !body.stripLeading().startsWith("{")) {
            throw new org.springframework.web.client.RestClientException(
                    "Overpass " + endpoint.getHost() + " antwortet ohne JSON (vermutlich eine Fehlerseite)");
        }
        return body;
    }
}
