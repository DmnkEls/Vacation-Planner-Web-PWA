package com.dmnkels.vacationplanner.integrations.weather;

import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Aktuelles Wetter an einem Ort über {@link OpenMeteoClient}, mit kleinem Cache (das Wetter ändert sich nicht im
 * Sekundentakt, die freie API soll geschont werden). Zeitlimit, Retry und CircuitBreaker sitzen im Client.
 */
@Service
public class WeatherService {

    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final int CACHE_MAX_ENTRIES = 500;
    private static final String CURRENT = "temperature_2m,wind_speed_10m,weather_code";

    private record CacheEntry(WeatherResponse value, Instant expiresAt) {
    }

    private final OpenMeteoClient client;
    private final ObjectMapper json;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public WeatherService(OpenMeteoClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    public WeatherResponse current(double lat, double lon) {
        Coordinates.check(lat, lon);
        String key = Coordinates.cacheKey(lat, lon);
        CacheEntry hit = cache.get(key);
        if (hit != null && hit.expiresAt().isAfter(Instant.now())) {
            return hit.value();
        }
        WeatherResponse fresh = fetch(lat, lon);
        if (cache.size() >= CACHE_MAX_ENTRIES) {
            cache.clear();
        }
        cache.put(key, new CacheEntry(fresh, Instant.now().plus(CACHE_TTL)));
        return fresh;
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
