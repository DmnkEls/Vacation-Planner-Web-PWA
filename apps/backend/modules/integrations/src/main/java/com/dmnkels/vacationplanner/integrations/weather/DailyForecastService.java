package com.dmnkels.vacationplanner.integrations.weather;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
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
    /** Stundenwerte für morgens/mittags/abends (#128) – in derselben Anfrage, Zeiten in Ortszeit ({@code timezone=auto}). */
    static final String HOURLY = "temperature_2m,weather_code,precipitation_probability";
    static final String STALE_HINT = "Wetterdienst nicht erreichbar – es gelten die zuletzt geladenen Werte.";

    /**
     * Ein Reisetag mit Vorhersage; fehlende Einzelwerte (z. B. Regenwahrscheinlichkeit) sind {@code null}.
     * {@code parts}: morgens, mittags, abends (#128) – leer, wenn es für den Tag keine Stundenwerte gibt.
     */
    public record Day(LocalDate date, int code, Double maxTempC, Double minTempC, Double precipitationMm,
                      Integer rainChance, Double windSpeedKmh, List<Part> parts) {
        public Day {
            parts = parts == null ? List.of() : List.copyOf(parts);
        }
    }

    /**
     * Ein Tagesabschnitt (#128) in Ortszeit: {@code MORNING} 6–11 Uhr, {@code MIDDAY} 11–17 Uhr, {@code EVENING}
     * 17–22 Uhr. Temperatur gemittelt, Wetter-Code der ungünstigste der Stunden (höherer WMO-Code = mehr Wetter),
     * Regenwahrscheinlichkeit die höchste.
     */
    public record Part(String part, Double tempC, Integer code, Integer rainChance) {
    }

    /** Abschnitt: Name, erste Stunde (einschließlich), letzte Stunde (ausschließlich). */
    private record PartDef(String name, int from, int to) {
    }

    private static final List<PartDef> PARTS = List.of(
            new PartDef("MORNING", 6, 11), new PartDef("MIDDAY", 11, 17), new PartDef("EVENING", 17, 22));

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
    /** Höchstens 500 Orte; alte Einträge bleiben bewusst liegen, damit bei einem Ausfall der letzte Stand gezeigt werden kann. */
    private final Cache<String, CacheEntry> cache = Caffeine.newBuilder().maximumSize(CACHE_MAX_ENTRIES).build();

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
        CacheEntry entry = cache.getIfPresent(key);
        Snapshot snapshot;
        boolean stale = false;
        if (entry != null && !refresh && entry.cachedAt().plus(CACHE_TTL).isAfter(now)) {
            snapshot = entry.snapshot();
        } else {
            // je Ort nur ein Laden; „Aktualisieren“ lädt neu, auch wenn gerade jemand anderes geladen hat
            java.util.concurrent.atomic.AtomicBoolean failed = new java.util.concurrent.atomic.AtomicBoolean();
            CacheEntry loaded = cache.asMap().compute(key, (k, old) -> {
                if (old != null && !refresh && old.cachedAt().plus(CACHE_TTL).isAfter(now)) {
                    return old;
                }
                try {
                    return new CacheEntry(fetch(lat, lon, now), now);
                } catch (WeatherUnavailableException e) {
                    if (old == null) {
                        throw e;
                    }
                    failed.set(true);
                    return old; // letzter Stand bleibt
                }
            });
            snapshot = loaded.snapshot();
            stale = failed.get();
        }
        List<Day> days = snapshot.days().stream()
                .filter(day -> !day.date().isBefore(start) && !day.date().isAfter(end))
                .toList();
        LocalDate horizonEnd = snapshot.days().isEmpty() ? null : snapshot.days().getLast().date();
        return new Result("ready", stale, snapshot.latitude(), snapshot.longitude(), snapshot.timezone(),
                snapshot.fetchedAt(), horizonEnd, days, stale ? STALE_HINT : null);
    }

    private Snapshot fetch(double lat, double lon, Instant now) {
        JsonNode root = json.readTree(client.forecast(lat, lon, Map.of("daily", DAILY, "hourly", HOURLY)));
        Map<LocalDate, List<Part>> parts = parts(root.path("hourly"));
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
                    doubleAt(daily, "wind_speed_10m_max", i),
                    parts.get(LocalDate.parse(time.get(i).asText()))));
        }
        if (days.isEmpty()) {
            throw new WeatherUnavailableException("Wetterdienst lieferte keine Tageswerte.", null);
        }
        return new Snapshot(root.path("latitude").asDouble(lat), root.path("longitude").asDouble(lon),
                root.path("timezone").asText("auto"), now, List.copyOf(days));
    }

    /** Stundenwerte je Tag zu den drei Abschnitten zusammenfassen; Stunden ohne Werte zählen nicht. */
    static Map<LocalDate, List<Part>> parts(JsonNode hourly) {
        JsonNode time = hourly.path("time");
        Map<LocalDate, List<Part>> result = new java.util.HashMap<>();
        Map<LocalDate, double[][]> acc = new java.util.TreeMap<>(); // je Abschnitt: Summe, Anzahl, max Code, max Regen
        for (int i = 0; i < time.size(); i++) {
            java.time.LocalDateTime at;
            try {
                at = java.time.LocalDateTime.parse(time.get(i).asText());
            } catch (java.time.format.DateTimeParseException e) {
                continue;
            }
            int hour = at.getHour();
            for (int p = 0; p < PARTS.size(); p++) {
                if (hour < PARTS.get(p).from() || hour >= PARTS.get(p).to()) {
                    continue;
                }
                double[][] day = acc.computeIfAbsent(at.toLocalDate(), d -> new double[][]{
                        {0, 0, -1, -1}, {0, 0, -1, -1}, {0, 0, -1, -1}});
                Double temp = doubleAt(hourly, "temperature_2m", i);
                Integer code = intAt(hourly, "weather_code", i);
                Integer rain = intAt(hourly, "precipitation_probability", i);
                if (temp != null) {
                    day[p][0] += temp;
                    day[p][1]++;
                }
                if (code != null) {
                    day[p][2] = Math.max(day[p][2], code);
                }
                if (rain != null) {
                    day[p][3] = Math.max(day[p][3], rain);
                }
            }
        }
        acc.forEach((date, day) -> {
            List<Part> list = new ArrayList<>();
            for (int p = 0; p < PARTS.size(); p++) {
                double[] v = day[p];
                if (v[1] == 0 && v[2] < 0 && v[3] < 0) {
                    continue;
                }
                list.add(new Part(PARTS.get(p).name(),
                        v[1] == 0 ? null : Math.round(v[0] / v[1] * 10) / 10.0,
                        v[2] < 0 ? null : (int) v[2],
                        v[3] < 0 ? null : (int) v[3]));
            }
            result.put(date, List.copyOf(list));
        });
        return result;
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
