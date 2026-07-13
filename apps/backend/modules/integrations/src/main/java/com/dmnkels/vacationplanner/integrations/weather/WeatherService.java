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
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Adapter für Open-Meteo (https://open-meteo.com) – kostenlos, kein API-Key.
 * Geschützt durch CircuitBreaker + Retry (Resilience4j): bei anhaltenden Fehlern
 * öffnet der Breaker und der Aufruf schlägt kontrolliert fehl statt zu hängen.
 */
@Service
public class WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherService.class);

    private final RestClient client;
    private CircuitBreaker circuitBreaker;
    private Retry retry;

    public WeatherService(@Value("${app.integrations.open-meteo.base-url:https://api.open-meteo.com}") String baseUrl) {
        this.client = RestClient.builder().baseUrl(baseUrl).build();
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
                .build());
    }

    public WeatherResponse current(double lat, double lon) {
        try {
            return Retry.decorateFunction(retry, cb ->
                    circuitBreaker.executeSupplier(() -> fetch(lat, lon))).apply(null);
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
