package com.dmnkels.vacationplanner.integrations.menus;

import com.dmnkels.vacationplanner.integrations.exchange.ExchangeRateService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Nachtlauf (#116): Ergebnis speichern, Kategorie in Euro, Eingaben prüfen. */
class MenuServiceTest {

    record Saved(String id, String status, String currency, Integer count, BigDecimal typical, Integer level) {
    }

    static final class FakeRepo extends MenuRepository {
        final List<Saved> saved = new ArrayList<>();
        final List<String> enqueued = new ArrayList<>();

        FakeRepo() {
            super(null);
        }

        @Override public List<Row> findAll(Collection<String> ids) { return List.of(); }
        @Override public void enqueue(String osmId, String website, double lat, double lon, boolean requested, Instant now, Instant staleBefore) {
            enqueued.add(osmId + (requested ? "!" : ""));
        }
        @Override public void saveResult(String osmId, String status, String menuUrl, String currency, Integer count, BigDecimal typical,
                                         Integer level, String lines, Instant checkedAt) {
            saved.add(new Saved(osmId, status, currency, count, typical, level));
        }
    }

    static final class FakeReader extends MenuReader {
        MenuReader.Result next;

        FakeReader() {
            super(null);
        }

        @Override public Result read(String website) { return next; }
    }

    static final class FixedRates extends ExchangeRateService {
        FixedRates() {
            super(null, null);
        }

        @Override public Rate rate(String from, String to) {
            if (from.equals("JPY")) {
                return new Rate(from, to, new BigDecimal("0.00625"), LocalDate.parse("2026-12-05"), "EZB");
            }
            throw new IllegalArgumentException("unbekannt");
        }
    }

    final FakeRepo repo = new FakeRepo();
    final FakeReader reader = new FakeReader();
    final MenuService service = new MenuService(repo, reader, new FixedRates(), JsonMapper.builder().build(),
            Clock.fixed(Instant.parse("2026-12-05T01:30:00Z"), ZoneOffset.UTC), 10, "Europe/Berlin", 6);

    static MenuRepository.Row row(String website) {
        return new MenuRepository.Row("node/1", website, 35.0, 135.7, "QUEUED", null, null, null, null, null, null, null, null);
    }

    static List<MenuPrices.PriceLine> yen(int... amounts) {
        List<MenuPrices.PriceLine> lines = new ArrayList<>();
        for (int a : amounts) {
            lines.add(new MenuPrices.PriceLine("Gericht ¥" + a, BigDecimal.valueOf(a), "JPY"));
        }
        return lines;
    }

    @Test
    void speichertKategorieAusYenInEuro() throws Exception {
        reader.next = new MenuReader.Result("OK", "https://izakaya.example/menu", yen(220, 320, 380, 450, 650, 780, 1100, 1280));
        service.evaluate(row("https://izakaya.example"));

        Saved s = repo.saved.get(0);
        assertThat(s.status()).isEqualTo("OK");
        assertThat(s.currency()).isEqualTo("JPY");
        assertThat(s.count()).isEqualTo(8);
        assertThat(s.typical()).isEqualByComparingTo("780");   // oberes Viertel
        assertThat(s.level()).isEqualTo(1);                    // 780 ¥ ≈ 4,88 €
    }

    @Test
    void ohneKursBleibtDieKategorieLeerAberDerPreisStehtDa() throws Exception {
        reader.next = new MenuReader.Result("OK", "https://x.example/menu",
                List.of(6, 8, 9, 12, 14).stream().map(a -> new MenuPrices.PriceLine("x " + a + " ฿", BigDecimal.valueOf(a), "THB")).toList());
        service.evaluate(row("https://x.example"));
        assertThat(repo.saved.get(0).level()).isNull();
        assertThat(repo.saved.get(0).typical()).isEqualByComparingTo("12");
    }

    @Test
    void ohneKarteOderWebsite() throws Exception {
        reader.next = new MenuReader.Result("NO_MENU", null, List.of());
        service.evaluate(row("https://x.example"));
        service.evaluate(row(null));
        assertThat(repo.saved).extracting(Saved::status).containsExactly("NO_MENU", "NO_MENU");
    }

    @Test
    void vormerkenPrueftEingabenUndBegrenztDieAutomatik() {
        service.request(new MenuService.Request("node/7", "https://a.example", 1, 2));
        assertThatThrownBy(() -> service.request(new MenuService.Request("node/7", "javascript:alert(1)", 1, 2)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.request(new MenuService.Request("../etc", "https://a.example", 1, 2)))
                .isInstanceOf(IllegalArgumentException.class);
        List<MenuService.Request> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add(new MenuService.Request("node/" + i, "https://r" + i + ".example", 1, 2));
        }
        service.enqueueNearest(many);
        assertThat(repo.enqueued).hasSize(1 + MenuService.AUTO_PER_LIST).first().isEqualTo("node/7!");
    }
}
