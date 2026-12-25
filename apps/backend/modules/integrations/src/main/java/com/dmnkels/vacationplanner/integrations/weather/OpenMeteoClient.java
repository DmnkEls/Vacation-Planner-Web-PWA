package com.dmnkels.vacationplanner.integrations.weather;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

/**
 * Einziger Weg zu Open-Meteo (ADR-0015): nur vom Backend, mit eigenem User-Agent, mit Zeitlimit, mit Retry und
 * CircuitBreaker je Server (Vorhersage und Archiv sind getrennte Dienste). Der Client liefert die Rohantwort als
 * JSON-Text; das Auswerten übernehmen die Services. Ein nicht erreichbarer Dienst wird als
 * {@link WeatherUnavailableException} gemeldet – Aufrufer entscheiden, ob sie veraltete Daten ausgeben können.
 */
@Component
public class OpenMeteoClient {

    private static final Logger log = LoggerFactory.getLogger(OpenMeteoClient.class);

    enum Server {
        FORECAST("/v1/forecast"), ARCHIVE("/v1/archive");

        final String path;

        Server(String path) {
            this.path = path;
        }
    }

    private final URI forecastBase;
    private final URI archiveBase;
    private final String userAgent;
    private final RestClient client;
    private final CircuitBreaker forecastBreaker;
    private final CircuitBreaker archiveBreaker;
    private final Retry retry;

    @Autowired
    public OpenMeteoClient(
            @Value("${app.integrations.open-meteo.base-url:https://api.open-meteo.com}") String forecastBaseUrl,
            @Value("${app.integrations.open-meteo.archive-base-url:https://archive-api.open-meteo.com}") String archiveBaseUrl,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this(URI.create(forecastBaseUrl), URI.create(archiveBaseUrl), userAgent, RestClient.builder().requestFactory(factory()));
    }

    OpenMeteoClient(URI forecastBase, URI archiveBase, String userAgent, RestClient.Builder builder) {
        this.forecastBase = forecastBase;
        this.archiveBase = archiveBase;
        this.userAgent = userAgent;
        this.client = builder.build();
        this.forecastBreaker = CircuitBreaker.of("open-meteo", breakerConfig());
        this.archiveBreaker = CircuitBreaker.of("open-meteo-archive", breakerConfig());
        this.retry = Retry.of("open-meteo", RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(500))
                .retryExceptions(Exception.class)
                // ein offener CircuitBreaker darf nicht auch noch wiederholt werden
                .ignoreExceptions(CallNotPermittedException.class)
                .build());
    }

    /** Vorhersage-Server (aktuelles Wetter, Tagesvorhersage bis 16 Tage). */
    public String forecast(double lat, double lon, Map<String, Object> query) {
        return call(Server.FORECAST, forecastBase, lat, lon, query);
    }

    /** Archiv-Server (gemessene Werte der letzten Jahre, Quelle der klimatischen Mittelwerte). */
    public String archive(double lat, double lon, Map<String, Object> query) {
        return call(Server.ARCHIVE, archiveBase, lat, lon, query);
    }

    /** Zeitzone eines Orts (z. B. „Europe/Lisbon“) – für Ortszeiten aus Buchungen (#114); leer, wenn unbekannt. */
    public java.util.Optional<String> timezone(double lat, double lon) {
        try {
            String body = call(Server.FORECAST, forecastBase, lat, lon, Map.of("forecast_days", 1, "current", "temperature_2m"));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"timezone\"\\s*:\\s*\"([A-Za-z_]+(?:/[A-Za-z0-9_+-]+)*)\"").matcher(body == null ? "" : body);
            return m.find() ? java.util.Optional.of(m.group(1)) : java.util.Optional.empty();
        } catch (RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    /** Nur für Tests: Zugang zum CircuitBreaker eines Servers. */
    CircuitBreaker breaker(Server server) {
        return server == Server.FORECAST ? forecastBreaker : archiveBreaker;
    }

    private static CircuitBreakerConfig breakerConfig() {
        return CircuitBreakerConfig.custom()
                .failureRateThreshold(50)
                .slowCallRateThreshold(80)
                .slowCallDurationThreshold(Duration.ofSeconds(3))
                .waitDurationInOpenState(Duration.ofSeconds(20))
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .build();
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return factory;
    }

    private String call(Server server, URI base, double lat, double lon, Map<String, Object> query) {
        CircuitBreaker breaker = breaker(server);
        try {
            String body = Retry.decorateSupplier(retry, () -> breaker.executeSupplier(() -> get(base, server, lat, lon, query))).get();
            com.dmnkels.vacationplanner.integrations.Outages.ok("Open-Meteo " + server);
            return body;
        } catch (CallNotPermittedException e) {
            log.warn("[open-meteo] {} CircuitBreaker offen – Aufruf blockiert: {}", server, e.getMessage());
            throw new WeatherUnavailableException("Wetterdienst aktuell nicht verfügbar (CircuitBreaker offen).", e);
        } catch (Exception e) {
            com.dmnkels.vacationplanner.integrations.Outages.failed("Open-Meteo " + server, e);
            log.warn("[open-meteo] {} nicht erreichbar: {}", server, e.getMessage());
            throw new WeatherUnavailableException("Wetterdienst nicht erreichbar.", e);
        }
    }

    private String get(URI base, Server server, double lat, double lon, Map<String, Object> query) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromUri(base)
                .path(server.path)
                .queryParam("latitude", lat)
                .queryParam("longitude", lon)
                .queryParam("timezone", "auto");
        query.forEach(uri::queryParam);
        return client.get()
                .uri(uri.build().encode().toUri())
                .header(HttpHeaders.USER_AGENT, userAgent)
                .retrieve()
                .body(String.class);
    }
}
