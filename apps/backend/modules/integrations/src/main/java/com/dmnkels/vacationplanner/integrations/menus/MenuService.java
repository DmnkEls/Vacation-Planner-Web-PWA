package com.dmnkels.vacationplanner.integrations.menus;

import com.dmnkels.vacationplanner.integrations.exchange.ExchangeRateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Speisekarten auswerten (#116, Stufe 1 ohne LLM). Restaurants werden vorgemerkt – auf Wunsch oder automatisch die
 * nächsten einer Unterkunft – und nachts nacheinander abgearbeitet: Website → Karte → Preise per Regel →
 * Preiskategorie. Ein Ergebnis gilt 30 Tage. Stufe 2 (#111) setzt an derselben Stelle das Sprachmodell an.
 */
@Service
public class MenuService {

    private static final Logger log = LoggerFactory.getLogger(MenuService.class);
    static final Duration VALID = Duration.ofDays(30);
    static final int AUTO_PER_LIST = 15;

    /** Antwort für die App: ein Restaurant und was über seine Karte bekannt ist. */
    public record MenuInfo(String id, String status, String menuUrl, String currency, BigDecimal priceTypical,
                           Integer priceLevel, Integer priceCount, Instant checkedAt) {
    }

    /** Vormerken: OSM-Objekt mit Website (aus der Restaurantliste) und Lage. */
    public record Request(String id, String website, double latitude, double longitude) {
    }

    private final MenuRepository repository;
    private final MenuReader reader;
    private final ExchangeRateService rates;
    private final ObjectMapper json;
    private final Clock clock;
    private final int perNight;
    private final ZoneId nightZone;
    private final int lastHour;
    private final AtomicBoolean running = new AtomicBoolean();

    public MenuService(MenuRepository repository, MenuReader reader, ExchangeRateService rates, ObjectMapper json, Clock clock,
                       @Value("${app.menus.per-night:120}") int perNight,
                       @Value("${app.menus.zone:Europe/Berlin}") String nightZone,
                       @Value("${app.menus.last-hour:6}") int lastHour) {
        this.repository = repository;
        this.reader = reader;
        this.rates = rates;
        this.json = json;
        this.clock = clock;
        this.perNight = perNight;
        this.nightZone = ZoneId.of(nightZone);
        this.lastHour = lastHour;
    }

    public List<MenuInfo> find(List<String> ids) {
        return repository.findAll(ids.stream().filter(MenuService::validId).distinct().limit(200).toList()).stream()
                .map(r -> new MenuInfo(r.osmId(), r.status(), r.menuUrl(), r.currency(), r.priceTypical(), r.priceLevel(),
                        r.priceCount(), r.checkedAt()))
                .toList();
    }

    /** Einzelnes Restaurant auf Wunsch vormerken. */
    public void request(Request request) {
        validate(request);
        Instant now = clock.instant();
        repository.enqueue(request.id(), request.website(), request.latitude(), request.longitude(), true, now, now.minus(VALID));
    }

    /** Die nächsten Restaurants einer Liste automatisch vormerken (höchstens {@value #AUTO_PER_LIST}). */
    public void enqueueNearest(List<Request> requests) {
        Instant now = clock.instant();
        requests.stream().limit(AUTO_PER_LIST).forEach(r -> {
            validate(r);
            repository.enqueue(r.id(), r.website(), r.latitude(), r.longitude(), false, now, now.minus(VALID));
        });
    }

    /** Nachtlauf: ab 2:15 Uhr bis höchstens {@code lastHour} Uhr, ein Restaurant nach dem anderen. */
    @Scheduled(cron = "${app.menus.cron:0 15 2 * * *}", zone = "${app.menus.zone:Europe/Berlin}")
    public void nightly() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        int done = 0;
        try {
            for (MenuRepository.Row row : repository.due(perNight)) {
                if (ZonedDateTime.now(clock.withZone(nightZone)).getHour() >= lastHour) {
                    break;
                }
                evaluate(row);
                done++;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            running.set(false);
            log.info("[menus] Nachtlauf: {} Speisekarten ausgewertet", done);
        }
    }

    void evaluate(MenuRepository.Row row) throws InterruptedException {
        Instant now = clock.instant();
        if (row.website() == null) {
            repository.saveResult(row.osmId(), "NO_MENU", null, null, null, null, null, null, now);
            return;
        }
        MenuReader.Result result = reader.read(row.website());
        if (!"OK".equals(result.status())) {
            repository.saveResult(row.osmId(), result.status(), result.menuUrl(), null, result.lines().size(), null, null,
                    linesJson(result.lines()), now);
            return;
        }
        String currency = MenuPrices.mainCurrency(result.lines());
        List<BigDecimal> prices = result.lines().stream().filter(l -> l.currency().equals(currency))
                .map(MenuPrices.PriceLine::amount).toList();
        BigDecimal typical = PriceLevel.typical(prices);
        Integer level = null;
        if (typical != null) {
            try {
                BigDecimal eur = typical.multiply(rates.rate(currency, "EUR").rate());
                level = PriceLevel.of(eur);
            } catch (RuntimeException e) {
                log.debug("[menus] kein Kurs für {}: {}", currency, e.getMessage());
            }
        }
        repository.saveResult(row.osmId(), typical == null ? "NO_PRICES" : "OK", result.menuUrl(), currency, prices.size(),
                typical, level, linesJson(result.lines()), now);
    }

    private String linesJson(List<MenuPrices.PriceLine> lines) {
        try {
            return json.writeValueAsString(lines);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void validate(Request r) {
        if (!validId(r.id())) {
            throw new IllegalArgumentException("Restaurant-Kennung wie node/123 angeben.");
        }
        String w = r.website() == null ? "" : r.website().trim().toLowerCase(Locale.ROOT);
        if (!(w.startsWith("https://") || w.startsWith("http://")) || w.length() > 500) {
            throw new IllegalArgumentException("Nur Websites mit http oder https.");
        }
        if (!Double.isFinite(r.latitude()) || Math.abs(r.latitude()) > 90 || !Double.isFinite(r.longitude()) || Math.abs(r.longitude()) > 180) {
            throw new IllegalArgumentException("Koordinaten müssen zwischen -90 und 90 bzw. -180 und 180 liegen.");
        }
    }

    static boolean validId(String id) {
        return id != null && id.matches("(node|way|relation)/\\d{1,15}");
    }
}
