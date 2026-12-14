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
import java.util.Comparator;
import java.util.LinkedHashMap;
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
    static final Duration COOL_DOWN = Duration.ofMinutes(2);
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
    /** Bekanntheit der Orte (#109); ohne Bean (z. B. in Tests) bleibt es bei „hat Wikidata-Eintrag“. */
    private SightPopularity popularity = places -> places;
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

    /** Welche Liste: Speisebetriebe (#24) oder Orte für Aktivitäten (#109) – eigener Cache-Schlüssel und eigene Abfrage. */
    private enum Kind { FOOD, SIGHTS, SHOPS }

    /** Stand eines Umkreises: Eintrag aus dem Speicher (oder {@code null} = wird geladen) und Hinweise dazu. */
    private record State(PlaceCacheEntry entry, boolean stale, boolean refreshing, String hint) {
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPopularity(SightPopularity popularity) {
        this.popularity = popularity;
    }

    public RestaurantResponse find(double lat, double lon, int radiusM, String cuisine, Boolean open) {
        validate(lat, lon, radiusM);
        String cuisineCode = cuisine == null ? "" : cuisine.trim().toLowerCase(Locale.ROOT);
        State state = state(Kind.FOOD, lat, lon, radiusM,
                "OpenStreetMap ist gerade überlastet, deshalb fehlen die Restaurants in der Nähe. Die App versucht es in ein paar Minuten von selbst erneut.");
        if (state.entry() == null) {
            return RestaurantResponse.loading(lat, lon, radiusM);
        }
        return ready(state.entry(), cuisineCode, open, state.stale(), state.refreshing(), state.hint());
    }

    /**
     * Filter für Orte im Umkreis (#109); jeder Wert {@code null} = egal.
     *
     * @param categories Codes aus {@link Sights}; leer = alle
     * @param setting    {@code indoor} oder {@code outdoor}; Orte mit unbekannter Lage bleiben dabei sichtbar
     * @param sort       {@code distance} (Standard) oder {@code known} (mit Wikidata-Eintrag zuerst, dann Entfernung)
     */
    public record SightFilter(List<String> categories, Boolean open, Boolean free, Boolean wheelchair, String setting, String sort) {
    }

    /** Supermärkte und Läden im Umkreis, für den Wocheneinkauf in der Nähe der Unterkunft (#219). */
    public RestaurantResponse findShops(double lat, double lon, int radiusM, Boolean open) {
        validate(lat, lon, radiusM);
        State state = state(Kind.SHOPS, lat, lon, radiusM,
                "OpenStreetMap ist gerade überlastet, deshalb fehlen die Läden in der Nähe. Die App versucht es in ein paar Minuten von selbst erneut.");
        if (state.entry() == null) {
            return RestaurantResponse.loading(lat, lon, radiusM);
        }
        return ready(state.entry(), "", open, state.stale(), state.refreshing(), state.hint());
    }

    public SightResponse findSights(double lat, double lon, int radiusM, SightFilter filter) {
        validate(lat, lon, radiusM);
        if (filter.setting() != null && !List.of("indoor", "outdoor").contains(filter.setting())) {
            throw new IllegalArgumentException("„setting“ ist indoor oder outdoor.");
        }
        if (filter.sort() != null && !List.of("distance", "known").contains(filter.sort())) {
            throw new IllegalArgumentException("„sort“ ist distance oder known.");
        }
        State state = state(Kind.SIGHTS, lat, lon, radiusM,
                "OpenStreetMap ist gerade überlastet, deshalb fehlen die Orte in der Nähe. Die App versucht es in ein paar Minuten von selbst erneut.");
        if (state.entry() == null) {
            return SightResponse.loading(lat, lon, radiusM);
        }
        return readySights(state.entry(), filter, state.stale(), state.refreshing(), state.hint());
    }

    /** Standard-Umkreise, wie sie die App zuerst anzeigt – dafür lohnt sich das Vorabholen. */
    public static final int WARM_FOOD_RADIUS_M = 1000;
    public static final int WARM_SIGHTS_RADIUS_M = 2000;

    /**
     * Holt Restaurants und Orte für Unternehmungen um den Punkt vorab in den Zwischenspeicher, damit die erste
     * Anfrage eines Nutzers sofort antwortet. Fehlt ein Eintrag, wird er geholt; ein veralteter nur, wenn
     * {@code refreshStale}. Läuft im Hintergrund-Thread (ein Auftrag nach dem anderen), wartet also nicht.
     *
     * @return wie viele Abfragen tatsächlich gestartet wurden (0 bis 2)
     */
    public int warm(double lat, double lon, boolean refreshStale) {
        validate(lat, lon, WARM_FOOD_RADIUS_M);
        Instant now = clock.instant();
        int started = 0;
        for (Kind kind : List.of(Kind.FOOD, Kind.SIGHTS)) {
            int radius = kind == Kind.FOOD ? WARM_FOOD_RADIUS_M : WARM_SIGHTS_RADIUS_M;
            String key = keyFor(kind, lat, lon, radius);
            Optional<PlaceCacheEntry> entry = cache.find(key);
            if (entry.isPresent() && (!refreshStale || entry.get().fetchedAt().plus(FRESH).isAfter(now))) {
                continue;
            }
            if (refreshAsync(kind, key, lat, lon, radius, now)) {
                started++;
            }
        }
        return started;
    }

    private State state(Kind kind, double lat, double lon, int radiusM, String unavailable) {
        Instant now = clock.instant();
        String key = keyFor(kind, lat, lon, radiusM);

        Optional<PlaceCacheEntry> entry = cache.find(key);
        if (entry.isPresent()) {
            PlaceCacheEntry cached = entry.get();
            if (cached.fetchedAt().plus(FRESH).isAfter(now)) {
                return new State(cached, false, false, null);
            }
            // Läuft für diesen Umkreis schon ein Holen (andere Anfrage), zählt das ebenfalls als „wird aktualisiert“.
            boolean refreshing = refreshAsync(kind, key, lat, lon, radiusM, now) || inFlight.contains(key);
            String hint = refreshing
                    ? "Letzter Stand vom " + format(cached.fetchedAt(), cached.zoneId()) + " Uhr – eine aktuelle Liste wird gerade geladen."
                    : "Letzter Stand vom " + format(cached.fetchedAt(), cached.zoneId())
                        + " Uhr. Der Dienst antwortet gerade nicht – die Angaben können sich geändert haben.";
            return new State(cached, true, refreshing, hint);
        }

        if (refreshAsync(kind, key, lat, lon, radiusM, now)) {
            return new State(null, false, true, null);
        }
        // Nicht gestartet: entweder es läuft schon (dann gleich fertig) oder der Dienst hat gerade versagt.
        if (!inFlight.contains(key) && failedRecently(key, now)) {
            throw new RestaurantsUnavailableException(unavailable, null);
        }
        return new State(null, false, true, null);
    }

    private static String keyFor(Kind kind, double lat, double lon, int radiusM) {
        return switch (kind) {
            case FOOD -> PlaceCacheEntry.key(lat, lon, radiusM);
            case SIGHTS -> PlaceCacheEntry.sightsKey(lat, lon, radiusM);
            case SHOPS -> PlaceCacheEntry.shopsKey(lat, lon, radiusM);
        };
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
    private boolean refreshAsync(Kind kind, String key, double lat, double lon, int radiusM, Instant now) {
        if (inFlight.contains(key) || failedRecently(key, now)) {
            return false;
        }
        if (!inFlight.add(key)) {
            return false;
        }
        try {
            executor.execute(() -> fetch(kind, key, lat, lon, radiusM));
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
    private void fetch(Kind kind, String key, double lat, double lon, int radiusM) {
        try {
            String raw = switch (kind) {
                case FOOD -> overpass.fetchFood(lat, lon, radiusM);
                case SIGHTS -> overpass.fetchSights(lat, lon, radiusM);
                case SHOPS -> overpass.fetchShops(lat, lon, radiusM);
            };
            List<Place> places = switch (kind) {
                case FOOD -> parser.parse(json.readTree(raw), lat, lon);
                case SIGHTS -> popularity.enrich(parser.parseSights(json.readTree(raw), lat, lon));
                case SHOPS -> parser.parseShops(json.readTree(raw), lat, lon);
            };
            String zone = zoneLookup.zoneFor(lat, lon);
            cache.save(PlaceCacheEntry.of(key, lat, lon, radiusM, zone, clock.instant(), places));
            failedAt.remove(key);
            log.info("[{}] {} Treffer für {} (Ortszeitzone {})", kind == Kind.FOOD ? "restaurants" : "sights", places.size(), key, zone);
        } catch (Exception e) {
            failedAt.put(key, clock.instant());
            log.warn("[restaurants] Overpass-Aufruf für {} fehlgeschlagen: {}", key, e.getMessage(), e);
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
                    place.mapUrl(), place.latitude(), place.longitude(), place.addressLine(), place.website(),
                    place.diets(), place.wheelchair(), place.readableName()));
        }
        return new RestaurantResponse("ready", stale, refreshing, cached.latitude(), cached.longitude(),
                cached.radiusM(), cached.fetchedAt(), zone.getId(), LOCAL_TIME.format(local), cached.places().size(),
                List.copyOf(items), RestaurantResponse.Source.OPENSTREETMAP, null, hint);
    }

    private SightResponse readySights(PlaceCacheEntry cached, SightFilter filter, boolean stale, boolean refreshing, String hint) {
        Instant now = clock.instant();
        ZoneId zone = zoneOf(cached.zoneId());
        ZonedDateTime local = now.atZone(zone);
        Set<String> wanted = filter.categories() == null ? Set.of() : Set.copyOf(filter.categories());
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<SightResponse.SightItem> items = new ArrayList<>();
        for (Place place : cached.places()) {
            Sights.Category category = Sights.of(place.category());
            if (category == null) {
                continue;
            }
            counts.merge(category.code(), 1, Integer::sum);
            if (!wanted.isEmpty() && !wanted.contains(category.code())) {
                continue;
            }
            if ("indoor".equals(filter.setting()) && Boolean.FALSE.equals(category.indoor())
                    || "outdoor".equals(filter.setting()) && Boolean.TRUE.equals(category.indoor())) {
                continue;
            }
            if (Boolean.TRUE.equals(filter.free()) && !Boolean.TRUE.equals(place.free())) {
                continue;
            }
            if (Boolean.TRUE.equals(filter.wheelchair()) && !"yes".equals(place.wheelchair()) && !"limited".equals(place.wheelchair())) {
                continue;
            }
            Boolean openNow = openNow(place, local);
            if (Boolean.TRUE.equals(filter.open()) && !Boolean.TRUE.equals(openNow)) {
                continue;
            }
            items.add(new SightResponse.SightItem(
                    place.osmId(), place.name(), category.code(), category.label(), category.indoor(), place.distanceM(),
                    place.openingHours(), openNow, place.free(), place.wheelchair(), place.wikidata() != null,
                    place.wikidata(), place.website(), place.mapUrl(), place.latitude(), place.longitude(), place.addressLine(),
                    place.languages(), place.readableName()));
        }
        if ("known".equals(filter.sort())) {
            // mehr Wikipedia-Sprachen zuerst, dann „hat Wikidata-Eintrag“; stabil, sonst bleibt die Entfernung
            items.sort(Comparator.comparing((SightResponse.SightItem item) -> item.languages() == null ? -1 : item.languages()).reversed()
                    .thenComparing(item -> !item.known()));
        }
        List<SightResponse.SightItem> shown = items.size() > MAX_ITEMS ? items.subList(0, MAX_ITEMS) : items;
        List<SightResponse.CategoryCount> categories = new ArrayList<>();
        for (Sights.Category category : Sights.all()) {
            Integer count = counts.get(category.code());
            if (count != null) {
                categories.add(new SightResponse.CategoryCount(category.code(), category.label(), count));
            }
        }
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        return new SightResponse("ready", stale, refreshing, cached.latitude(), cached.longitude(), cached.radiusM(),
                cached.fetchedAt(), zone.getId(), LOCAL_TIME.format(local), total, List.copyOf(categories),
                List.copyOf(shown), RestaurantResponse.Source.OPENSTREETMAP, null, hint);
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
            case "supermarket": return "Supermarkt";
            case "convenience": return "Laden";
            default: return "Restaurant";
        }
    }
}
