package com.dmnkels.vacationplanner.integrations.restaurants;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ablauf des Services ohne Netz und Datenbank: erst „loading“, dann aus dem Speicher; dieselbe Anfrage am selben
 * Tag erreicht den Dienst kein zweites Mal; ein alter Stand bleibt sichtbar, wenn der Dienst ausfällt.
 */
class RestaurantServiceTest {

    private static final double LAT = 38.7167;
    private static final double LON = -9.1333;
    /** Freitag, 12:30 UTC – in Lissabon (WET) ebenfalls 12:30. */
    private static final Instant START = Instant.parse("2026-11-27T12:30:00Z");

    private final MutableClock clock = new MutableClock(START);
    private final ManualExecutor executor = new ManualExecutor();
    private final FakeOverpass overpass = new FakeOverpass();
    private final FakeCache cache = new FakeCache();
    private final ObjectMapper json = JsonMapper.builder().build();
    private final AtomicInteger zoneLookups = new AtomicInteger();

    private RestaurantService service() {
        return new RestaurantService(overpass, new OverpassParser(), (lat, lon) -> {
            zoneLookups.incrementAndGet();
            return "Europe/Lisbon";
        }, cache, json, clock, executor);
    }

    private static String element(String name, String amenity, String cuisine, String hours, double lat, double lon) {
        return "{\"type\":\"node\",\"id\":" + Math.abs(name.hashCode()) + ",\"lat\":" + lat + ",\"lon\":" + lon
                + ",\"tags\":{\"name\":\"" + name + "\",\"amenity\":\"" + amenity + "\","
                + (cuisine == null ? "" : "\"cuisine\":\"" + cuisine + "\",")
                + (hours == null ? "" : "\"opening_hours\":\"" + hours + "\",")
                + "\"addr:street\":\"Rua A\"}}";
    }

    private static String body(String... elements) {
        return "{\"elements\":[" + String.join(",", elements) + "]}";
    }

    @Test
    void ersteAnfrageLaedtImHintergrundDanachKommtAllesAusDemSpeicher() {
        RestaurantService service = service();
        overpass.response = body(
                element("Tasca do Kiko", "restaurant", "portuguese", "Mo-Fr 12:00-15:00, 18:30-21:30; Sa 12:00-16:00", 38.7172, -9.1340),
                element("Pizza Roma", "restaurant", "italian;Pizza", "Mo-Su 11:00-23:00", 38.7180, -9.1310),
                element("Café Nova", "cafe", "coffee_shop", null, 38.7200, -9.1300),
                element("Sushi Bar", "restaurant", "japanese", "Mo-Fr 18:00-22:00", 38.7160, -9.1330));

        RestaurantResponse loading = service.find(LAT, LON, 1000, null, null);
        assertThat(loading.status()).isEqualTo("loading");
        assertThat(loading.retryAfterSeconds()).isEqualTo(RestaurantResponse.RETRY_AFTER_SECONDS);
        assertThat(loading.items()).isEmpty();
        assertThat(loading.hint()).contains("OpenStreetMap");
        assertThat(overpass.calls.get()).as("noch nicht gefragt").isZero();

        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(1);
        assertThat(overpass.lastQuery).contains("around:1000,38.716700,-9.133300");
        assertThat(cache.saves.get()).isEqualTo(1);
        assertThat(zoneLookups.get()).as("Ortszeitzone einmal je Abruf").isEqualTo(1);

        RestaurantResponse ready = service.find(LAT, LON, 1000, null, null);
        assertThat(ready.status()).isEqualTo("ready");
        assertThat(ready.stale()).isFalse();
        assertThat(ready.refreshing()).isFalse();
        assertThat(ready.items()).extracting(RestaurantResponse.RestaurantItem::name)
                .containsExactly("Tasca do Kiko", "Sushi Bar", "Pizza Roma", "Café Nova");
        assertThat(ready.total()).isEqualTo(4);
        assertThat(ready.fetchedAt()).isEqualTo(START);
        assertThat(ready.zone()).isEqualTo("Europe/Lisbon");
        assertThat(ready.localTime()).isEqualTo("12:30");
        assertThat(ready.source().attribution()).isEqualTo("© OpenStreetMap-Mitwirkende");
        assertThat(ready.hint()).isNull();
        RestaurantResponse.RestaurantItem kiko = ready.items().get(0);
        assertThat(kiko.kind()).isEqualTo("RESTAURANT");
        assertThat(kiko.kindLabel()).isEqualTo("Restaurant");
        assertThat(kiko.cuisineLabel()).isEqualTo("portugiesisch");
        assertThat(kiko.openNow()).isTrue();
        assertThat(kiko.openingHours()).startsWith("Mo-Fr 12:00");
        assertThat(kiko.mapUrl()).startsWith("https://www.openstreetmap.org/node/");
        assertThat(kiko.address()).isEqualTo("Rua A");
        assertThat(ready.items().get(1).openNow()).isFalse();
        assertThat(ready.items().get(2).cuisineLabel()).isEqualTo("italienisch, Pizza");
        assertThat(ready.items().get(3).openNow()).as("keine Öffnungszeiten erfasst").isNull();
        assertThat(ready.items().get(3).kindLabel()).isEqualTo("Café");
        assertThat(ready.items().get(1).distanceM()).isLessThan(ready.items().get(2).distanceM());

        // dieselbe Anfrage am selben Tag: kein zweiter Dienst_abfrage (Abnahmekriterium)
        service.find(LAT, LON, 1000, null, null);
        service.find(LAT + 0.00004, LON, 1000, null, null);
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(1);
        assertThat(cache.saves.get()).isEqualTo(1);
    }

    @Test
    void nachEinemTagWirdDerAlteStandGezeigtUndErneuert() {
        RestaurantService service = service();
        overpass.response = body(element("Tasca do Kiko", "restaurant", "portuguese", "24/7", 38.7172, -9.1340));
        service.find(LAT, LON, 1000, null, null);
        executor.runAll();

        clock.advance(java.time.Duration.ofHours(25));
        RestaurantResponse stale = service.find(LAT, LON, 1000, null, null);
        assertThat(stale.status()).isEqualTo("ready");
        assertThat(stale.stale()).isTrue();
        assertThat(stale.refreshing()).isTrue();
        assertThat(stale.items()).hasSize(1);
        assertThat(stale.fetchedAt()).isEqualTo(START);
        assertThat(stale.hint()).contains("Letzter Stand vom").contains("27.11.").contains("wird gerade geladen");

        overpass.response = body(element("Neu", "restaurant", "portuguese", "24/7", 38.7172, -9.1340));
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(2);
        RestaurantResponse fresh = service.find(LAT, LON, 1000, null, null);
        assertThat(fresh.stale()).isFalse();
        assertThat(fresh.items()).extracting(RestaurantResponse.RestaurantItem::name).containsExactly("Neu");
        assertThat(fresh.fetchedAt()).isEqualTo(clock.instant());
    }

    @Test
    void dienstAusOhneSpeicherGibtHinweisUndSperrtKurz() {
        RestaurantService service = service();
        overpass.fail = true;

        assertThat(service.find(LAT, LON, 1000, null, null).status()).isEqualTo("loading");
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(1);
        assertThat(cache.saves.get()).isZero();

        assertThatThrownBy(() -> service.find(LAT, LON, 1000, null, null))
                .isInstanceOf(RestaurantsUnavailableException.class)
                .hasMessageContaining("OpenStreetMap ist gerade überlastet");
        // Sperre: kein erneuter Versuch vor Ablauf der Karenzzeit
        assertThatThrownBy(() -> service.find(LAT, LON, 1000, null, null)).isInstanceOf(RestaurantsUnavailableException.class);
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(1);

        clock.advance(RestaurantService.COOL_DOWN.plusSeconds(1));
        assertThat(service.find(LAT, LON, 1000, null, null).status()).as("nach der Sperre wieder ein Versuch").isEqualTo("loading");
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(2);
    }

    @Test
    void dienstAusMitAltemEintragLaesstDieListeStehen() {
        RestaurantService service = service();
        overpass.response = body(element("Tasca do Kiko", "restaurant", "portuguese", "24/7", 38.7172, -9.1340));
        service.find(LAT, LON, 1000, null, null);
        executor.runAll();

        clock.advance(java.time.Duration.ofHours(25));
        overpass.fail = true;
        RestaurantResponse first = service.find(LAT, LON, 1000, null, null);
        assertThat(first.stale()).isTrue();
        assertThat(first.refreshing()).isTrue();
        executor.runAll();
        RestaurantResponse second = service.find(LAT, LON, 1000, null, null);
        assertThat(second.status()).isEqualTo("ready");
        assertThat(second.stale()).isTrue();
        assertThat(second.refreshing()).isFalse();
        assertThat(second.hint()).contains("Letzter Stand vom").contains("antwortet gerade nicht");
        assertThat(second.items()).extracting(RestaurantResponse.RestaurantItem::name).containsExactly("Tasca do Kiko");
    }

    @Test
    void filtertNachKuecheUndGeoeffnet() {
        RestaurantService service = service();
        overpass.response = body(
                element("Tasca do Kiko", "restaurant", "portuguese", "Mo-Fr 12:00-15:00, 18:30-21:30; Sa 12:00-16:00", 38.7172, -9.1340),
                element("Pizza Roma", "restaurant", "italian;Pizza", "Mo-Su 11:00-23:00", 38.7180, -9.1310),
                element("Café Nova", "cafe", "coffee_shop", null, 38.7200, -9.1300),
                element("Sushi Bar", "restaurant", "japanese", "Mo-Fr 18:00-22:00", 38.7160, -9.1330));
        service.find(LAT, LON, 1000, null, null);
        executor.runAll();

        assertThat(service.find(LAT, LON, 1000, " ITALIAN ", null).items()).extracting(RestaurantResponse.RestaurantItem::name).containsExactly("Pizza Roma");
        assertThat(service.find(LAT, LON, 1000, null, true).items()).extracting(RestaurantResponse.RestaurantItem::name)
                .as("unbekannte Öffnungszeiten zählen nicht als offen").containsExactly("Tasca do Kiko", "Pizza Roma");
        assertThat(service.find(LAT, LON, 1000, "italian", true).items()).hasSize(1);
        assertThat(service.find(LAT, LON, 1000, null, false).items()).hasSize(4);
        RestaurantResponse none = service.find(LAT, LON, 1000, "nope", null);
        assertThat(none.items()).isEmpty();
        assertThat(none.total()).as("Treffer im Umkreis bleiben als Zahl stehen").isEqualTo(4);
    }

    @Test
    void hochstensHundertNaechsteTreffer() {
        RestaurantService service = service();
        List<String> elements = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            elements.add(element("B" + i, "restaurant", "regional", "24/7", 38.7167 + i * 0.00005, LON));
        }
        overpass.response = body(elements.toArray(String[]::new));
        service.find(LAT, LON, 1000, null, null);
        executor.runAll();

        RestaurantResponse ready = service.find(LAT, LON, 1000, null, null);
        assertThat(ready.items()).hasSize(RestaurantService.MAX_ITEMS);
        assertThat(ready.total()).isEqualTo(150);
        assertThat(ready.items().get(0).name()).isEqualTo("B0");
    }

    @Test
    void gleichzeitigeAnfragenTeilenSichEinHolen() {
        RestaurantService service = service();
        overpass.response = body(element("Tasca do Kiko", "restaurant", "portuguese", "24/7", 38.7172, -9.1340));
        assertThat(service.find(LAT, LON, 1000, null, null).status()).isEqualTo("loading");
        assertThat(service.find(LAT, LON, 1000, null, null).status()).isEqualTo("loading");
        assertThat(service.find(LAT, LON, 1000, null, null).status()).isEqualTo("loading");
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(1);
        assertThat(service.find(LAT, LON, 1000, null, null).status()).isEqualTo("ready");
    }

    @Test
    void ungueltigeEingabenWerdenAbgewiesen() {
        RestaurantService service = service();
        assertThatThrownBy(() -> service.find(95, LON, 1000, null, null)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Koordinaten");
        assertThatThrownBy(() -> service.find(LAT, 200, 1000, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.find(Double.NaN, LON, 1000, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.find(LAT, LON, 50, null, null)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Umkreis");
        assertThatThrownBy(() -> service.find(LAT, LON, 5001, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.find(LAT, LON, 100, null, null).status()).isEqualTo("loading");
        assertThat(service.find(LAT, LON, 5000, null, null).status()).isEqualTo("loading");
        assertThat(overpass.calls.get()).isZero();
    }

    @Test
    void ortszeitBestimmtGeoeffnetNichtDieServeruhr() {
        // Tokyo: Server-Uhr 12:30 UTC wäre in Europa Mittag, in Tokyo ist es 21:30 – dort schließt das lokale Lokal um 22:00
        RestaurantService tokyo = new RestaurantService(overpass, new OverpassParser(), (lat, lon) -> "Asia/Tokyo", cache, json,
                clock, executor);
        overpass.response = body(element("Ramen", "restaurant", "ramen", "Mo-Su 11:00-15:00, 18:00-22:00", 35.6812, 139.7671));
        tokyo.find(35.6812, 139.7671, 1000, null, null);
        executor.runAll();
        RestaurantResponse ready = tokyo.find(35.6812, 139.7671, 1000, null, null);
        assertThat(ready.localTime()).isEqualTo("21:30");
        assertThat(ready.items().get(0).openNow()).isTrue();
    }

    // ---------- Orte für Aktivitäten (#109) ----------

    private static String sight(long id, String name, String tags, double lat, double lon) {
        return "{\"type\":\"node\",\"id\":" + id + ",\"lat\":" + lat + ",\"lon\":" + lon
                + ",\"tags\":{\"name\":\"" + name + "\"" + (tags.isEmpty() ? "" : "," + tags) + "}}";
    }

    private static final RestaurantService.SightFilter ALL = new RestaurantService.SightFilter(null, null, null, null, null, null);

    private SightResponse readySights(RestaurantService service, RestaurantService.SightFilter filter) {
        service.findSights(LAT, LON, 2000, ALL);
        executor.runAll();
        return service.findSights(LAT, LON, 2000, filter);
    }

    private void lisbonSights() {
        overpass.sightsResponse = body(
                sight(1, "Museu do Azulejo", "\"tourism\":\"museum\",\"wikidata\":\"Q1\",\"wheelchair\":\"yes\",\"opening_hours\":\"Tu-Su 10:00-18:00\"", 38.7170, -9.1335),
                sight(2, "Miradouro da Graça", "\"tourism\":\"viewpoint\",\"fee\":\"no\"", 38.7175, -9.1330),
                sight(3, "Sé de Lisboa", "\"amenity\":\"place_of_worship\",\"tourism\":\"attraction\",\"wikidata\":\"Q2\",\"fee\":\"no\"", 38.7300, -9.1400),
                sight(4, "Jardim da Estrela", "\"leisure\":\"park\",\"website\":\"javascript:alert(1)\"", 38.7140, -9.1600),
                sight(5, "Ohne Kategorie", "\"shop\":\"bakery\"", 38.7168, -9.1334),
                sight(2, "Miradouro da Graça", "\"tourism\":\"viewpoint\",\"fee\":\"no\"", 38.7175, -9.1330));
    }

    @Test
    void orteKommenWieRestaurantsErstLoadingDannNachEntfernung() {
        RestaurantService service = service();
        lisbonSights();

        SightResponse loading = service.findSights(LAT, LON, 2000, ALL);
        assertThat(loading.status()).isEqualTo("loading");
        executor.runAll();
        assertThat(overpass.sightCalls.get()).isEqualTo(1);
        assertThat(overpass.calls.get()).as("Restaurants bleiben unberührt").isZero();

        SightResponse ready = service.findSights(LAT, LON, 2000, ALL);
        assertThat(ready.status()).isEqualTo("ready");
        assertThat(ready.items()).extracting(SightResponse.SightItem::name)
                .containsExactly("Museu do Azulejo", "Miradouro da Graça", "Sé de Lisboa", "Jardim da Estrela");
        assertThat(ready.total()).isEqualTo(4);
        assertThat(ready.categories()).extracting(SightResponse.CategoryCount::code)
                .containsExactly("museum", "worship", "viewpoint", "park");
        SightResponse.SightItem se = ready.items().get(2);
        assertThat(se.category()).isEqualTo("worship");
        assertThat(se.known()).isTrue();
        assertThat(se.free()).isTrue();
        assertThat(ready.items().get(3).website()).as("nur http(s)").isNull();
        assertThat(cache.entries).containsKey(PlaceCacheEntry.sightsKey(LAT, LON, 2000));
    }

    @Test
    void orteLassenSichFilternUndBekannteZuerstSortieren() {
        RestaurantService service = service();
        lisbonSights();
        readySights(service, ALL);

        assertThat(service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(List.of("park", "viewpoint"), null, null, null, null, null)).items())
                .extracting(SightResponse.SightItem::name).containsExactly("Miradouro da Graça", "Jardim da Estrela");
        assertThat(service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(null, null, null, null, "indoor", null)).items())
                .as("drinnen: Museum, dazu Orte mit unbekannter Lage").extracting(SightResponse.SightItem::name)
                .containsExactly("Museu do Azulejo", "Sé de Lisboa");
        assertThat(service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(null, null, true, null, null, null)).items())
                .extracting(SightResponse.SightItem::name).containsExactly("Miradouro da Graça", "Sé de Lisboa");
        assertThat(service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(null, null, null, true, null, null)).items())
                .extracting(SightResponse.SightItem::name).containsExactly("Museu do Azulejo");
        // Freitag 12:30 Ortszeit: Museum offen (Di–So), die anderen ohne Öffnungszeiten fallen bei „nur offen“ weg
        assertThat(service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(null, true, null, null, null, null)).items())
                .extracting(SightResponse.SightItem::name).containsExactly("Museu do Azulejo");
        assertThat(service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(null, null, null, null, null, "known")).items())
                .extracting(SightResponse.SightItem::name)
                .containsExactly("Museu do Azulejo", "Sé de Lisboa", "Miradouro da Graça", "Jardim da Estrela");
    }

    @Test
    void ungueltigeOrtFilterSindEingabefehler() {
        RestaurantService service = service();
        assertThatThrownBy(() -> service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(null, null, null, null, "dach", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.findSights(LAT, LON, 2000, new RestaurantService.SightFilter(null, null, null, null, null, "sterne")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Uhr, die man weiterstellt – für „ein Tag später“. */
    @Test
    void warmHoltFehlendeListenVorabUndLaesstFrischeInRuhe() {
        RestaurantService service = service();

        assertThat(service.warm(LAT, LON, false)).as("Restaurants und Orte").isEqualTo(2);
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(1);
        assertThat(overpass.sightCalls.get()).isEqualTo(1);

        assertThat(service.warm(LAT, LON, true)).as("frisch: nichts zu tun").isZero();
        // die erste Anfrage eines Nutzers kommt danach sofort aus dem Speicher
        assertThat(service.find(LAT, LON, RestaurantService.WARM_FOOD_RADIUS_M, null, null).status()).isEqualTo("ready");
    }

    @Test
    void warmErneuertVeralteteListenNurAufWunsch() {
        RestaurantService service = service();
        service.warm(LAT, LON, false);
        executor.runAll();
        clock.advance(java.time.Duration.ofHours(25));

        assertThat(service.warm(LAT, LON, false)).as("alt, aber nicht erneuern").isZero();
        assertThat(service.warm(LAT, LON, true)).isEqualTo(2);
        executor.runAll();
        assertThat(overpass.calls.get()).isEqualTo(2);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(java.time.Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    /** Führt Aufträge erst, wenn der Test es sagt – so bleibt „loading“ sichtbar. */
    private static final class ManualExecutor implements Executor {
        private final Deque<Runnable> tasks = new ArrayDeque<>();

        @Override
        public void execute(Runnable command) {
            tasks.add(command);
        }

        void runAll() {
            Runnable task;
            while ((task = tasks.poll()) != null) {
                task.run();
            }
        }
    }

    private static final class FakeOverpass implements OverpassClient {
        final AtomicInteger calls = new AtomicInteger();
        volatile String response = "{\"elements\":[]}";
        volatile boolean fail;
        volatile String lastQuery;
        volatile String sightsResponse = "{\"elements\":[]}";
        final AtomicInteger sightCalls = new AtomicInteger();

        @Override
        public String fetchCountry(double lat, double lon) {
            throw new UnsupportedOperationException("hier nicht gebraucht");
        }

        @Override
        public String fetchSights(double lat, double lon, int radiusM) {
            sightCalls.incrementAndGet();
            if (fail) {
                throw new IllegalStateException("Dienst antwortet nicht (500)");
            }
            return sightsResponse;
        }

        @Override
        public String fetchFood(double lat, double lon, int radiusM) {
            calls.incrementAndGet();
            lastQuery = String.format(Locale.ROOT, "around:%d,%.6f,%.6f", radiusM, lat, lon);
            if (fail) {
                throw new IllegalStateException("Dienst antwortet nicht (500)");
            }
            return response;
        }
    }

    private static final class FakeCache implements PlaceCacheRepository {
        final Map<String, PlaceCacheEntry> entries = new HashMap<>();
        final AtomicInteger saves = new AtomicInteger();

        @Override
        public Optional<PlaceCacheEntry> find(String key) {
            return Optional.ofNullable(entries.get(key));
        }

        @Override
        public void save(PlaceCacheEntry entry) {
            saves.incrementAndGet();
            entries.put(entry.key(), entry);
        }

        @Override
        public void deleteOlderThan(Instant before) {
            entries.values().removeIf(e -> e.fetchedAt().isBefore(before));
        }
    }
}
