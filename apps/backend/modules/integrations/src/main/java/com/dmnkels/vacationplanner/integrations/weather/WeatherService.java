package com.dmnkels.vacationplanner.integrations.weather;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wetter über Open-Meteo, abgesichert mit Timeouts, Retry, CircuitBreaker und einem kleinen
 * Cache (das Wetter ändert sich nicht im Sekundentakt, die freie API soll geschont werden).
 */
@Service
public class WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherService.class);
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final int CACHE_MAX_ENTRIES = 500;

    private record CacheEntry(WeatherResponse value, Instant expiresAt) {
    }

    private final RestClient client;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private CircuitBreaker circuitBreaker;
    private Retry retry;

    public WeatherService(@Value("${app.integrations.open-meteo.base-url:https://api.open-meteo.com}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @PostConstruct
    void init() {
        this.circuitBreaker = CircuitBreaker.of("open-meteo", CircuitBreakerConfig.custom()
                .failureRateThreshold(50)
                .slowCallRateThreshold(80)
                .slowCallDurationThreshold(Duration.ofSeconds(3))
                .waitDurationInOpenState(Duration.ofSeconds(20))
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .build());
        this.retry = Retry.of("open-meteo", RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(500))
                .retryExceptions(Exception.class)
                // ein offener CircuitBreaker darf nicht auch noch wiederholt werden
                .ignoreExceptions(CallNotPermittedException.class)
                .build());
    }

    public WeatherResponse current(double lat, double lon) {
        if (lat < -90 || lat > 90 || lon < -180 || lon > 180 || Double.isNaN(lat) || Double.isNaN(lon)) {
            throw new IllegalArgumentException("Ungültige Koordinaten (lat -90..90, lon -180..180).");
        }
        // ~1 km Raster reicht für Wetter und lässt Anfragen aus der Nähe den Cache teilen
        String key = String.format(java.util.Locale.ROOT, "%.2f,%.2f", lat, lon);
        CacheEntry hit = cache.get(key);
        if (hit != null && hit.expiresAt().isAfter(Instant.now())) {
            return hit.value();
        }
        try {
            WeatherResponse fresh = Retry.decorateFunction(retry, cb ->
                    circuitBreaker.executeSupplier(() -> fetch(lat, lon))).apply(null);
            if (cache.size() >= CACHE_MAX_ENTRIES) {
                cache.clear();
            }
            cache.put(key, new CacheEntry(fresh, Instant.now().plus(CACHE_TTL)));
            return fresh;
        } catch (CallNotPermittedException e) {
            log.warn("[weather] CircuitBreaker offen – Aufruf blockiert: {}", e.getMessage());
            throw new WeatherUnavailableException("Wetterdienst aktuell nicht verfügbar (CircuitBreaker offen).", e);
        } catch (Exception e) {
            throw new WeatherUnavailableException("Wetterdienst nicht erreichbar.", e);
        }
    }

    private WeatherResponse fetch(double lat, double lon) {
        return client.get()
                .uri(uri -> uri.path("/v1/forecast")
                        .queryParam("latitude", lat)
                        .queryParam("longitude", lon)
                        .queryParam("current", "temperature_2m,wind_speed_10m,weather_code")
                        .build())
                .retrieve()
                .body(WeatherResponse.class);
    }
}
