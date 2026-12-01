package com.dmnkels.vacationplanner.integrations.restaurants;

import tools.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Restaurants in der Nähe einer Unterkunft (#24). Der Ablauf folgt ADR-0015: Overpass wird nie aus dem Browser
 * aufgerufen, immer mit Zeitlimit, und jede Anfrage bleibt einen Tag im Zwischenspeicher – dieselbe Anfrage am
 * selben Tag erreicht den Dienst kein zweites Mal.
 * <p>
 * Weil die öffentliche Overpass-Instanz für einen Umkreis oft 30–60 s braucht, wird nie auf sie gewartet: Die erste
 * Anfrage startet das Holen in einem einzigen Hintergrund-Thread (Overpass will nicht parallel befragt werden) und
 * antwortet mit {@code status = "loading"}; die Oberfläche fragt nach ein paar Sekunden erneut. Ein veralteter
 * Eintrag wird sofort ausgeliefert und nebenbei erneuert ({@code stale = true}). Scheitert der Dienst, bleibt es bei
 * einer kurzen Sperre je Umkreis und einem Hinweis – die Reise selbst bleibt nutzbar.
 */
@Service
public class RestaurantService {

    private static final Logger log = LoggerFactory.getLogger(RestaurantService.class);
    /** Wie lange ein Ergebnis als frisch gilt (Issue: Cache ≥ 24 h). */
    static final Duration FRESH = Duration.ofHours(24);
    /** Nach einem Fehlschlag so lange nicht erneut versuchen – sonst staut sich die Warteschlange vor einem toten Dienst. */
    static final Duration COOL_DOWN = Duration.ofMinutes(5);
    static final int MIN_RADIUS_M = 100;
    static final int MAX_RADIUS_M = 5_000;
    static final int DEFAULT_RADIUS_M = 1_000;
    /** Die nächsten Treffer reichen – weiter weg isst niemand „in der Nähe“. */
    static final int MAX_ITEMS = 100;

    private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY);
    private static final DateTimeFormatter FETCHED_AT = DateTimeFormatter.ofPattern("d.MM. HH:mm", Locale.GERMANY);

    private final OverpassClient overpass;
    private final OverpassParser parser;
    private final TimeZoneLookup zoneLookup;
    private final PlaceCacheRepository cache;
    private final ObjectMapper json;
    private final Clock clock;
    private final Executor executor;

    /** Umkreise, für die gerade geholen wird – eine Anfrage je Umkreis, auch wenn viele gleichzeitig fragen. */
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();
    /** Umkreise mit letztem Fehlschlag – für die Sperre und den Hinweis. */
    private final Map<String, Instant> failedAt = new ConcurrentHashMap<>();

    @Autowired
    public RestaurantService(OverpassClient overpass, OverpassParser parser, TimeZoneLookup zoneLookup,
                             PlaceCacheRepository cache, ObjectMapper json, Clock clock) {
        this(overpass, parser, zoneLookup, cache, json, clock,
                Executors.newSingleThreadExecutor(r -> {
                    Thread thread = new Thread(r, "overpass-fetch");
                    thread.setDaemon(true);
                    return thread;
                }));
    }

    RestaurantService(OverpassClient overpass, OverpassParser parser, TimeZoneLookup zoneLookup,
                      PlaceCacheRepository cache, ObjectMapper json, Clock clock, Executor executor) {
        this.overpass = overpass;
        this.parser = parser;
        this.zoneLookup = zoneLookup;
        this.cache = cache;
        this.json = json;
        this.clock = clock;
        this.executor = executor;
    }

    @PreDestroy
    void shutdown() {
        if (executor instanceof java.util.concurrent.ExecutorService service) {
            service.shutdownNow();
        }
    }

    public RestaurantResponse find(double lat, double lon, int radiusM, String cuisine, Boolean open) {
        validate(lat, lon, radiusM);
        String cuisineCode = cuisine == null ? "" : cuisine.trim().toLowerCase(Locale.ROOT);
        Instant now = clock.instant();
        String key = PlaceCacheEntry.key(lat, lon, radiusM);

        Optional<PlaceCacheEntry> entry = cache.find(key);
        if (entry.isPresent()) {
            PlaceCacheEntry cached = entry.get();
            if (cached.fetchedAt().plus(FRESH).isAfter(now)) {
                return ready(cached, cuisineCode, open, false, false, null);
            }
            // Läuft für diesen Umkreis schon ein Holen (andere Anfrage), zählt das ebenfalls als „wird aktualisiert“.
            boolean refreshing = refreshAsync(key, lat, lon, radiusM, now) || inFlight.contains(key);
            Instant failed = failedAt.get(key);
            String hint = refreshing
                    ? "Letzter Stand vom " + format(cached.fetchedAt(), cached.zoneId()) + " Uhr – eine aktuelle Liste wird gerade geladen."
                    : "Letzter Stand vom " + format(cached.fetchedAt(), cached.zoneId())
                        + " Uhr. Der Dienst antwortet gerade nicht – die Angaben können sich geändert haben.";
            return ready(cached, cuisineCode, open, true, refreshing, hint);
        }

        if (refreshAsync(key, lat, lon, radiusM, now)) {
            return RestaurantResponse.loading(lat, lon, radiusM);
        }
        // Nicht gestartet: entweder es läuft schon (dann gleich fertig) oder der Dienst hat gerade versagt.
        if (!inFlight.contains(key) && failedRecently(key, now)) {
            throw new RestaurantsUnavailableException(
                    "Die Restaurants in der Nähe konnten nicht geladen werden. Alles andere in der Reise funktioniert weiter – versuche es später erneut.",
                    null);
        }
        return RestaurantResponse.loading(lat, lon, radiusM);
    }

    private void validate(double lat, double lon, int radiusM) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new IllegalArgumentException("Ungültige Koordinaten (lat -90..90, lon -180..180).");
        }
        if (radiusM < MIN_RADIUS_M || radiusM > MAX_RADIUS_M) {
            throw new IllegalArgumentException("Der Umkreis muss zwischen " + MIN_RADIUS_M + " und " + MAX_RADIUS_M + " Metern liegen.");
        }
    }

    /**
     * Startet das Holen, wenn für diesen Umkreis nichts läuft und die Sperre nach einem Fehlschlag abgelaufen ist.
     * {@code true} nur, wenn dieser Aufruf den Auftrag tatsächlich gestartet hat.
     */
    private boolean refreshAsync(String key, double lat, double lon, int radiusM, Instant now) {
        if (inFlight.contains(key) || failedRecently(key, now)) {
            return false;
        }
        if (!inFlight.add(key)) {
            return false;
        }
        try {
            executor.execute(() -> fetch(key, lat, lon, radiusM));
        } catch (RuntimeException e) {
            inFlight.remove(key);
            throw e;
        }
        return true;
    }

    private boolean failedRecently(String key, Instant now) {
        Instant failed = failedAt.get(key);
        return failed != null && failed.plus(COOL_DOWN).isAfter(now);
    }

    /** Läuft im Hintergrund-Thread: holen, kürzen, speichern. Ein Fehlschlag wird nur geloggt und gemerkt. */
    private void fetch(String key, double lat, double lon, int radiusM) {
        try {
            String raw = overpass.fetchFood(lat, lon, radiusM);
            List<Place> places = parser.parse(json.readTree(raw), lat, lon);
            String zone = zoneLookup.zoneFor(lat, lon);
            cache.save(PlaceCacheEntry.of(lat, lon, radiusM, zone, clock.instant(), places));
            failedAt.remove(key);
            log.info("[restaurants] {} Treffer für {} (Ortszeitzone {})", places.size(), key, zone);
        } catch (Exception e) {
            failedAt.put(key, clock.instant());
            log.warn("[restaurants] Overpass-Aufruf für {} fehlgeschlagen: {}", key, e.getMessage());
        } finally {
            inFlight.remove(key);
        }
    }

    private RestaurantResponse ready(PlaceCacheEntry cached, String cuisineCode, Boolean open, boolean stale,
                                     boolean refreshing, String hint) {
        Instant now = clock.instant();
        ZoneId zone = zoneOf(cached.zoneId());
        ZonedDateTime local = now.atZone(zone);
        List<RestaurantResponse.RestaurantItem> items = new ArrayList<>();
        for (Place place : cached.places()) {
            if (items.size() >= MAX_ITEMS) {
                break;
            }
            if (!cuisineCode.isEmpty() && !place.cuisines().contains(cuisineCode)) {
                continue;
            }
            Boolean openNow = openNow(place, local);
            if (Boolean.TRUE.equals(open) && !Boolean.TRUE.equals(openNow)) {
                continue;
            }
            items.add(new RestaurantResponse.RestaurantItem(
                    place.osmId(), place.name(), place.amenity().toUpperCase(Locale.ROOT), kindLabel(place.amenity()),
                    place.cuisines(), Cuisines.label(place.cuisines()), place.distanceM(), place.openingHours(), openNow,
                    place.mapUrl(), place.latitude(), place.longitude(), place.addressLine()));
        }
        return new RestaurantResponse("ready", stale, refreshing, cached.latitude(), cached.longitude(),
                cached.radiusM(), cached.fetchedAt(), zone.getId(), LOCAL_TIME.format(local), cached.places().size(),
                List.copyOf(items), RestaurantResponse.Source.OPENSTREETMAP, null, hint);
    }

    private static Boolean openNow(Place place, ZonedDateTime local) {
        OpeningHours hours = OpeningHours.parse(place.openingHours());
        if (hours == null) {
            return null;
        }
        return hours.isOpenAt(local.toLocalDate(), local.getHour() * 60 + local.getMinute());
    }

    private ZoneId zoneOf(String zoneId) {
        if (zoneId == null || zoneId.isBlank()) {
            return clock.getZone();
        }
        try {
            return ZoneId.of(zoneId);
        } catch (RuntimeException e) {
            return clock.getZone();
        }
    }

    private String format(Instant instant, String zoneId) {
        return FETCHED_AT.format(instant.atZone(zoneOf(zoneId)));
    }

    private static String kindLabel(String amenity) {
        switch (amenity) {
            case "fast_food": return "Imbiss";
            case "cafe": return "Café";
            default: return "Restaurant";
        }
    }
}
