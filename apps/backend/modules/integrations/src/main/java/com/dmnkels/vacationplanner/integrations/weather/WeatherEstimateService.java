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
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Schätzung je Reisetag aus Vorjahren (#130) – für Tage, für die es (noch) keine Vorhersage gibt. Je Tag zählen
 * derselbe Kalendertag der letzten {@value #YEARS} Jahre und je {@value #SPREAD} Tage davor und danach (bis zu 21
 * Stichproben). Ausdrücklich keine Vorhersage: Regen ist der Anteil der Stichproben mit Regen, nicht eine
 * Wahrscheinlichkeit. Klima ändert sich nicht – der Cache hält einen Tag.
 */
@Service
public class WeatherEstimateService {

    private static final Logger log = LoggerFactory.getLogger(WeatherEstimateService.class);

    static final int YEARS = 3;
    static final int SPREAD = 3;
    static final int MAX_DAYS = 62;
    static final Duration CACHE_TTL = Duration.ofDays(1);
    static final int CACHE_MAX_ENTRIES = 200;
    static final String DAILY = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum";
    static final String HOURLY = "temperature_2m,weather_code,precipitation";
    /** Ab dieser Tagesmenge zählt eine Stichprobe als Regentag; je Tageszeit genügt weniger. */
    static final double RAINY_DAY_MM = 1.0;
    static final double RAINY_PART_MM = 0.5;

    /**
     * Ein geschätzter Tag. {@code rainShare}: Anteil der Stichproben mit Regen in Prozent. {@code parts}: morgens,
     * mittags, abends – {@code rainChance} ist dort ebenfalls ein Anteil der Stichproben.
     */
    public record EstimateDay(LocalDate date, Integer code, Double maxTempC, Double minTempC, Integer rainShare,
                              int samples, List<DailyForecastService.Part> parts) {
    }

    public record Estimates(double latitude, double longitude, int years, Instant fetchedAt, List<EstimateDay> days) {
    }

    private record CacheEntry(Estimates result, Instant at) {
    }

    /** Messwerte eines Tages im Archiv. */
    record Measured(Double max, Double min, Double precipitation, Integer code) {
    }

    /** Summen einer Tageszeit an einem Archivtag. */
    static final class PartAcc {
        double tempSum;
        int tempN;
        double precipitation;
        int maxCode = -1;
    }

    private static final String[] PART_NAMES = {"MORNING", "MIDDAY", "EVENING"};
    private static final int[][] PART_HOURS = {{6, 11}, {11, 17}, {17, 22}};

    private final OpenMeteoClient client;
    private final ObjectMapper json;
    private final Clock clock;
    /** Höchstens 200 Einträge; die Frische prüft {@code estimates} über die Uhr. */
    private final Cache<String, CacheEntry> cache = Caffeine.newBuilder().maximumSize(CACHE_MAX_ENTRIES).build();

    public WeatherEstimateService(OpenMeteoClient client, ObjectMapper json, Clock clock) {
        this.client = client;
        this.json = json;
        this.clock = clock;
    }

    public Estimates estimates(double lat, double lon, LocalDate start, LocalDate end) {
        Coordinates.check(lat, lon);
        if (start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("Zeitraum ungültig (start darf nicht nach end liegen).");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw new IllegalArgumentException("Zeitraum zu lang (höchstens " + MAX_DAYS + " Tage).");
        }
        String key = Coordinates.cacheKey(lat, lon) + ":" + start + ":" + end;
        CacheEntry hit = cache.getIfPresent(key);
        if (hit != null && hit.at().plus(CACHE_TTL).isAfter(clock.instant())) {
            return hit.result();
        }
        // je Schlüssel nur ein Laden: mehrere Archivabfragen je Jahr sollen nicht doppelt laufen
        return cache.asMap().compute(key, (k, old) -> {
            Instant now = clock.instant();
            if (old != null && old.at().plus(CACHE_TTL).isAfter(now)) {
                return old;
            }
            return new CacheEntry(load(lat, lon, start, end, now), now);
        }).result();
    }

    private Estimates load(double lat, double lon, LocalDate start, LocalDate end, Instant now) {
        Map<LocalDate, Measured> daily = new HashMap<>();
        Map<LocalDate, PartAcc[]> hourly = new HashMap<>();
        int years = 0;
        // Das Archiv reicht nur bis vor wenigen Tagen; liegt die Reise weniger als ein Jahr entfernt, ragt das
        // Vorjahr sonst über heute hinaus und der Dienst lehnt die ganze Anfrage ab.
        LocalDate archiveLast = LocalDate.now(clock).minusDays(5);
        for (int back = 1; back <= YEARS; back++) {
            LocalDate from = start.minusDays(SPREAD).minusYears(back);
            LocalDate to = end.plusDays(SPREAD).minusYears(back);
            if (to.isAfter(archiveLast)) {
                to = archiveLast;
            }
            if (from.isAfter(to)) {
                continue;
            }
            try {
                JsonNode root = json.readTree(client.archive(lat, lon, Map.of(
                        "daily", DAILY,
                        "hourly", HOURLY,
                        "start_date", from,
                        "end_date", to)));
                readDaily(root.path("daily"), daily);
                readHourly(root.path("hourly"), hourly);
                years++;
            } catch (WeatherUnavailableException e) {
                log.warn("[estimate] Archivjahr {} für {},{} fehlt: {}", back, lat, lon, e.getMessage());
            }
        }
        if (years == 0) {
            throw new WeatherUnavailableException("Werte der Vorjahre nicht verfügbar.", null);
        }
        List<EstimateDay> days = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            days.add(estimate(d, daily, hourly));
        }
        return new Estimates(lat, lon, years, now, List.copyOf(days));
    }

    static EstimateDay estimate(LocalDate date, Map<LocalDate, Measured> daily, Map<LocalDate, PartAcc[]> hourly) {
        List<LocalDate> samples = new ArrayList<>();
        for (int back = 1; back <= YEARS; back++) {
            for (int k = -SPREAD; k <= SPREAD; k++) {
                samples.add(date.plusDays(k).minusYears(back));
            }
        }
        double maxSum = 0;
        double minSum = 0;
        int tempN = 0;
        int rainy = 0;
        int rainN = 0;
        Map<Integer, Integer> codes = new HashMap<>();
        double[] partTemp = new double[3];
        int[] partTempN = new int[3];
        int[] partRainy = new int[3];
        int[] partN = new int[3];
        List<Map<Integer, Integer>> partCodes = List.of(new HashMap<>(), new HashMap<>(), new HashMap<>());
        for (LocalDate s : samples) {
            Measured m = daily.get(s);
            if (m != null) {
                if (m.max() != null && m.min() != null) {
                    maxSum += m.max();
                    minSum += m.min();
                    tempN++;
                }
                if (m.precipitation() != null) {
                    rainN++;
                    if (m.precipitation() >= RAINY_DAY_MM) {
                        rainy++;
                    }
                }
                if (m.code() != null) {
                    codes.merge(category(m.code()), 1, Integer::sum);
                }
            }
            PartAcc[] parts = hourly.get(s);
            if (parts != null) {
                for (int p = 0; p < 3; p++) {
                    PartAcc a = parts[p];
                    if (a.tempN > 0) {
                        partTemp[p] += a.tempSum / a.tempN;
                        partTempN[p]++;
                    }
                    if (a.tempN > 0 || a.maxCode >= 0) {
                        partN[p]++;
                        if (a.precipitation >= RAINY_PART_MM) {
                            partRainy[p]++;
                        }
                    }
                    if (a.maxCode >= 0) {
                        partCodes.get(p).merge(category(a.maxCode), 1, Integer::sum);
                    }
                }
            }
        }
        List<DailyForecastService.Part> parts = new ArrayList<>();
        for (int p = 0; p < 3; p++) {
            if (partN[p] == 0) {
                continue;
            }
            parts.add(new DailyForecastService.Part(PART_NAMES[p],
                    partTempN[p] == 0 ? null : round1(partTemp[p] / partTempN[p]),
                    mostFrequent(partCodes.get(p)),
                    (int) Math.round(100.0 * partRainy[p] / partN[p])));
        }
        return new EstimateDay(date, mostFrequent(codes),
                tempN == 0 ? null : round1(maxSum / tempN), tempN == 0 ? null : round1(minSum / tempN),
                rainN == 0 ? null : (int) Math.round(100.0 * rainy / rainN), Math.max(tempN, rainN), List.copyOf(parts));
    }

    /** Wetter-Codes zu Gruppen mit einem typischen Vertreter – so entscheidet die häufigste Wetterlage, nicht ein Ausreißer. */
    static int category(int code) {
        if (code <= 0) return 0;
        if (code <= 2) return 2;
        if (code == 3) return 3;
        if (code == 45 || code == 48) return 45;
        if (code >= 51 && code <= 57) return 51;
        if (code >= 61 && code <= 67) return 61;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return 71;
        if (code >= 80 && code <= 82) return 80;
        if (code >= 95) return 95;
        return 3;
    }

    private static Integer mostFrequent(Map<Integer, Integer> counts) {
        return counts.entrySet().stream()
                .max(Map.Entry.<Integer, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey).orElse(null);
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static void readDaily(JsonNode daily, Map<LocalDate, Measured> into) {
        JsonNode time = daily.path("time");
        for (int i = 0; i < time.size(); i++) {
            try {
                into.put(LocalDate.parse(time.get(i).asText()), new Measured(
                        DailyForecastService.doubleAt(daily, "temperature_2m_max", i),
                        DailyForecastService.doubleAt(daily, "temperature_2m_min", i),
                        DailyForecastService.doubleAt(daily, "precipitation_sum", i),
                        DailyForecastService.intAt(daily, "weather_code", i)));
            } catch (DateTimeParseException ignored) {
                // kaputter Eintrag im Archiv
            }
        }
    }

    private static void readHourly(JsonNode hourly, Map<LocalDate, PartAcc[]> into) {
        JsonNode time = hourly.path("time");
        for (int i = 0; i < time.size(); i++) {
            LocalDateTime at;
            try {
                at = LocalDateTime.parse(time.get(i).asText());
            } catch (DateTimeParseException e) {
                continue;
            }
            for (int p = 0; p < 3; p++) {
                if (at.getHour() < PART_HOURS[p][0] || at.getHour() >= PART_HOURS[p][1]) {
                    continue;
                }
                PartAcc a = into.computeIfAbsent(at.toLocalDate(), d -> new PartAcc[]{new PartAcc(), new PartAcc(), new PartAcc()})[p];
                Double temp = DailyForecastService.doubleAt(hourly, "temperature_2m", i);
                Double rain = DailyForecastService.doubleAt(hourly, "precipitation", i);
                Integer code = DailyForecastService.intAt(hourly, "weather_code", i);
                if (temp != null) {
                    a.tempSum += temp;
                    a.tempN++;
                }
                if (rain != null) {
                    a.precipitation += rain;
                }
                if (code != null) {
                    a.maxCode = Math.max(a.maxCode, code);
                }
            }
        }
    }
}
