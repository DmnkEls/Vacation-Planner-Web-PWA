package com.dmnkels.vacationplanner.integrations.weather;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Klimatische Mittelwerte als Orientierung für Reisetage ohne Vorhersage (#25, über 16 Tage hinaus): dieselben
 * Tage der letzten drei Jahre aus dem Open-Meteo-Archiv, gemittelt. Ein einzelnes Jahr mit Lücken darf fehlen;
 * erst wenn kein Jahr Werte liefert, gilt der Dienst als nicht erreichbar. Klima ändert sich nicht – der Cache
 * hält einen Tag.
 */
@Service
public class ClimateService {

    private static final Logger log = LoggerFactory.getLogger(ClimateService.class);

    static final Duration CACHE_TTL = Duration.ofDays(1);
    static final int CACHE_MAX_ENTRIES = 500;
    static final int YEARS = 3;
    /** Längere Zeiträume werden vom Anfang an auf dieses Fenster begrenzt (wie bisher im Frontend). */
    static final int MAX_WINDOW_DAYS = 21;
    static final String DAILY = "temperature_2m_max,temperature_2m_min,precipitation_sum";
    /** Ab dieser Tagesmenge zählt ein Tag als Regentag. */
    static final double RAINY_MM = 1.0;

    /** Mittelwerte für den Zeitraum; {@code rainyDays} ist der Durchschnitt pro Reisezeitraum über die Jahre. */
    public record Result(double latitude, double longitude, LocalDate start, LocalDate end, int years, int totalDays,
                         double avgMaxC, double avgMinC, double rainyDays, Instant fetchedAt) {
    }

    private record CacheEntry(Result value, Instant cachedAt) {
    }

    private final OpenMeteoClient client;
    private final ObjectMapper json;
    private final Clock clock;
    /** Höchstens 500 Einträge (vorher unbegrenzt); die Frische prüft {@code normals} über die Uhr. */
    private final Cache<String, CacheEntry> cache = Caffeine.newBuilder().maximumSize(CACHE_MAX_ENTRIES).build();

    public ClimateService(OpenMeteoClient client, ObjectMapper json, Clock clock) {
        this.client = client;
        this.json = json;
        this.clock = clock;
    }

    public Result normals(double lat, double lon, LocalDate start, LocalDate end) {
        Coordinates.check(lat, lon);
        if (start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("Zeitraum ungültig (start darf nicht nach end liegen).");
        }
        LocalDate windowEnd = end.isAfter(start.plusDays(MAX_WINDOW_DAYS - 1)) ? start.plusDays(MAX_WINDOW_DAYS - 1) : end;
        String key = Coordinates.cacheKey(lat, lon) + ":" + start + ":" + windowEnd;
        CacheEntry hit = cache.getIfPresent(key);
        if (hit != null && hit.cachedAt().plus(CACHE_TTL).isAfter(clock.instant())) {
            return hit.value();
        }
        // je Schlüssel nur ein Laden: gleichzeitige Anfragen warten auf das Ergebnis, statt das Archiv mehrfach zu fragen
        return cache.asMap().compute(key, (k, old) -> {
            Instant now = clock.instant();
            if (old != null && old.cachedAt().plus(CACHE_TTL).isAfter(now)) {
                return old;
            }
            return new CacheEntry(load(lat, lon, start, windowEnd, now), now);
        }).value();
    }

    private Result load(double lat, double lon, LocalDate start, LocalDate windowEnd, Instant now) {
        List<JsonNode> parts = new ArrayList<>();
        for (int yearsBack = 1; yearsBack <= YEARS; yearsBack++) {
            try {
                String raw = client.archive(lat, lon, Map.of(
                        "daily", DAILY,
                        "start_date", start.minusYears(yearsBack),
                        "end_date", windowEnd.minusYears(yearsBack)));
                parts.add(json.readTree(raw).path("daily"));
            } catch (WeatherUnavailableException e) {
                log.warn("[climate] Archivjahr {} für {},{} fehlt: {}", yearsBack, lat, lon, e.getMessage());
            }
        }
        Aggregates aggregates = aggregate(parts);
        if (aggregates.days() == 0) {
            throw new WeatherUnavailableException("Klimawerte nicht verfügbar.", null);
        }
        int lengthDays = (int) ChronoUnit.DAYS.between(start, windowEnd) + 1;
        Result result = new Result(lat, lon, start, windowEnd, parts.size(), lengthDays,
                aggregates.maxSum() / aggregates.days(), aggregates.minSum() / aggregates.days(),
                aggregates.rainy() * lengthDays / (double) aggregates.days(), now);
        return result;
    }

    private record Aggregates(double maxSum, double minSum, int rainy, int days) {
    }

    static Aggregates aggregate(List<JsonNode> parts) {
        double maxSum = 0;
        double minSum = 0;
        int rainy = 0;
        int days = 0;
        for (JsonNode daily : parts) {
            JsonNode time = daily.path("time");
            for (int i = 0; i < time.size(); i++) {
                Double hi = DailyForecastService.doubleAt(daily, "temperature_2m_max", i);
                Double lo = DailyForecastService.doubleAt(daily, "temperature_2m_min", i);
                if (hi == null || lo == null) {
                    continue; // das Archiv hat teils Lücken
                }
                maxSum += hi;
                minSum += lo;
                days++;
                Double precipitation = DailyForecastService.doubleAt(daily, "precipitation_sum", i);
                if (precipitation != null && precipitation >= RAINY_MM) {
                    rainy++;
                }
            }
        }
        return new Aggregates(maxSum, minSum, rainy, days);
    }
}
