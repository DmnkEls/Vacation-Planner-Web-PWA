package com.dmnkels.vacationplanner.integrations.weather;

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
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tagesvorhersage für einen Ort (#25). Open-Meteo liefert höchstens 16 Tage (heute + 15, in der Ortszeit des Ortes);
 * der Dienst lädt immer den ganzen Zeitraum und schneidet den gewünschten Zeitraum daraus zu – so teilen sich alle
 * Anfragen an einem Ort denselben Aufruf. Der Cache ist 15 Minuten frisch; „Aktualisieren“ umgeht ihn. Ist der Dienst
 * nicht erreichbar, bleiben die zuletzt geladenen Werte stehen und werden als veraltet markiert ({@code stale}).
 */
@Service
public class DailyForecastService {

    static final Duration CACHE_TTL = Duration.ofMinutes(15);
    static final int CACHE_MAX_ENTRIES = 500;
    /** Ein Reisezeitraum kann lang sein; mehr als ein Jahr wäre ein Fehler in der Anfrage. */
    static final int MAX_RANGE_DAYS = 366;
    static final String DAILY = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max,wind_speed_10m_max";
    static final String STALE_HINT = "Wetterdienst nicht erreichbar – es gelten die zuletzt geladenen Werte.";

    /** Ein Reisetag mit Vorhersage; fehlende Einzelwerte (z. B. Regenwahrscheinlichkeit) sind {@code null}. */
    public record Day(LocalDate date, int code, Double maxTempC, Double minTempC, Double precipitationMm,
                      Integer rainChance, Double windSpeedKmh) {
    }

    /** Was der Dienst an diesem Ort geliefert hat: der gesamte Vorhersagezeitraum. */
    public record Snapshot(double latitude, double longitude, String timezone, Instant fetchedAt, List<Day> days) {
    }

    /** Antwort an die Oberfläche: der angefragte Zeitraum, Stand der Daten und Hinweis bei veralteten Werten. */
    public record Result(String status, boolean stale, double latitude, double longitude, String timezone,
                         Instant fetchedAt, LocalDate horizonEnd, List<Day> days, String hint) {
    }

    private record CacheEntry(Snapshot snapshot, Instant cachedAt) {
    }

    private final OpenMeteoClient client;
    private final ObjectMapper json;
    private final Clock clock;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public DailyForecastService(OpenMeteoClient client, ObjectMapper json, Clock clock) {
        this.client = client;
        this.json = json;
        this.clock = clock;
    }

    /**
     * Tageswerte für [start, end] am Ort. Tage ohne Vorhersage (vor heute oder hinter dem 16-Tage-Fenster) fehlen in
     * der Antwort – die Oberfläche zeigt sie als „noch keine Vorhersage“.
     */
    public Result daily(double lat, double lon, LocalDate start, LocalDate end, boolean refresh) {
        Coordinates.check(lat, lon);
        if (start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("Zeitraum ungültig (start darf nicht nach end liegen).");
        }
        if (ChronoUnit.DAYS.between(start, end) > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("Zeitraum zu lang (höchstens " + MAX_RANGE_DAYS + " Tage).");
        }
        String key = Coordinates.cacheKey(lat, lon);
        Instant now = clock.instant();
        CacheEntry entry = cache.get(key);
        Snapshot snapshot;
        boolean stale = false;
        if (entry != null && !refresh && entry.cachedAt().plus(CACHE_TTL).isAfter(now)) {
            snapshot = entry.snapshot();
        } else {
            try {
                snapshot = fetch(lat, lon, now);
                if (cache.size() >= CACHE_MAX_ENTRIES) {
                    cache.clear();
                }
                cache.put(key, new CacheEntry(snapshot, now));
            } catch (WeatherUnavailableException e) {
                if (entry == null) {
                    throw e;
                }
                snapshot = entry.snapshot();
                stale = true;
            }
        }
        List<Day> days = snapshot.days().stream()
                .filter(day -> !day.date().isBefore(start) && !day.date().isAfter(end))
                .toList();
        LocalDate horizonEnd = snapshot.days().isEmpty() ? null : snapshot.days().getLast().date();
        return new Result("ready", stale, snapshot.latitude(), snapshot.longitude(), snapshot.timezone(),
                snapshot.fetchedAt(), horizonEnd, days, stale ? STALE_HINT : null);
    }

    private Snapshot fetch(double lat, double lon, Instant now) {
        JsonNode root = json.readTree(client.forecast(lat, lon, Map.of("daily", DAILY)));
        JsonNode daily = root.path("daily");
        JsonNode time = daily.path("time");
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < time.size(); i++) {
            days.add(new Day(LocalDate.parse(time.get(i).asText()),
                    intAt(daily, "weather_code", i),
                    doubleAt(daily, "temperature_2m_max", i),
                    doubleAt(daily, "temperature_2m_min", i),
                    doubleAt(daily, "precipitation_sum", i),
                    intAt(daily, "precipitation_probability_max", i),
                    doubleAt(daily, "wind_speed_10m_max", i)));
        }
        if (days.isEmpty()) {
            throw new WeatherUnavailableException("Wetterdienst lieferte keine Tageswerte.", null);
        }
        return new Snapshot(root.path("latitude").asDouble(lat), root.path("longitude").asDouble(lon),
                root.path("timezone").asText("auto"), now, List.copyOf(days));
    }

    static Integer intAt(JsonNode daily, String field, int i) {
        JsonNode value = daily.path(field);
        if (value.size() <= i || !value.get(i).isNumber()) {
            return null;
        }
        return value.get(i).asInt();
    }

    static Double doubleAt(JsonNode daily, String field, int i) {
        JsonNode value = daily.path(field);
        if (value.size() <= i || !value.get(i).isNumber()) {
            return null;
        }
        return value.get(i).asDouble();
    }
}
