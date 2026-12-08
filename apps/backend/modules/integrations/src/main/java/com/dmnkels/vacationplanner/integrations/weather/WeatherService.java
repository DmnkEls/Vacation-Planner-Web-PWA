package com.dmnkels.vacationplanner.integrations.weather;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Map;

/**
 * Aktuelles Wetter an einem Ort über {@link OpenMeteoClient}, mit kleinem Cache (das Wetter ändert sich nicht im
 * Sekundentakt, die freie API soll geschont werden). Zeitlimit, Retry und CircuitBreaker sitzen im Client.
 */
@Service
public class WeatherService {

    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final int CACHE_MAX_ENTRIES = 500;
    private static final String CURRENT = "temperature_2m,wind_speed_10m,weather_code";

    private final OpenMeteoClient client;
    private final ObjectMapper json;
    /** Läuft nach 15 Minuten ab, höchstens 500 Orte (die am längsten ungenutzten fliegen zuerst raus); gleichzeitige Anfragen für denselben Ort laden nur einmal. */
    private final Cache<String, WeatherResponse> cache = Caffeine.newBuilder()
            .maximumSize(CACHE_MAX_ENTRIES).expireAfterWrite(CACHE_TTL).build();

    public WeatherService(OpenMeteoClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    public WeatherResponse current(double lat, double lon) {
        Coordinates.check(lat, lon);
        return cache.get(Coordinates.cacheKey(lat, lon), key -> fetch(lat, lon));
    }

    private WeatherResponse fetch(double lat, double lon) {
        JsonNode root = json.readTree(client.forecast(lat, lon, Map.of("current", CURRENT)));
        JsonNode current = root.path("current");
        return new WeatherResponse(
                root.path("latitude").asDouble(lat),
                root.path("longitude").asDouble(lon),
                new WeatherResponse.Current(
                        current.path("temperature_2m").asDouble(),
                        current.path("wind_speed_10m").asDouble(),
                        current.path("weather_code").asInt()));
    }
}
