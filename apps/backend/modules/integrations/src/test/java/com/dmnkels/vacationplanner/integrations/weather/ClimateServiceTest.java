package com.dmnkels.vacationplanner.integrations.weather;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** Klimawerte: dieselben Tage der letzten drei Jahre, Lücken im Archiv, ein Jahr darf fehlen, Cache hält einen Tag. */
class ClimateServiceTest {

    private static final LocalDate START = LocalDate.of(2027, 7, 10);
    private static final Instant NOW = LocalDate.of(2026, 11, 29).atTime(10, 0).toInstant(ZoneOffset.UTC);

    private static final class ScriptedClient extends OpenMeteoClient {
        private final Deque<Object> answers = new ArrayDeque<>();
        final List<Map<String, Object>> queries = new ArrayList<>();

        ScriptedClient() {
            super(URI.create("https://api.test"), URI.create("https://archive.test"), "test", org.springframework.web.client.RestClient.builder());
        }

        ScriptedClient answer(String json) {
            answers.add(json);
            return this;
        }

        ScriptedClient fail() {
            answers.add(new WeatherUnavailableException("Wetterdienst nicht erreichbar.", null));
            return this;
        }

        @Override
        public String archive(double lat, double lon, Map<String, Object> query) {
            queries.add(query);
            Object next = answers.poll();
            if (next instanceof WeatherUnavailableException e) {
                throw e;
            }
            return (String) next;
        }
    }

    private static final class MutableClock extends Clock {
        private Instant instant = NOW;

        void advance(java.time.Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private record Sut(ClimateService service, ScriptedClient client, MutableClock clock) {
    }

    private static Sut sut() {
        ScriptedClient client = new ScriptedClient();
        MutableClock clock = new MutableClock();
        return new Sut(new ClimateService(client, JSON, clock), client, clock);
    }

    private static String year(int firstTemp, double... rain) {
        StringBuilder time = new StringBuilder();
        StringBuilder max = new StringBuilder();
        StringBuilder min = new StringBuilder();
        StringBuilder sum = new StringBuilder();
        for (int i = 0; i < rain.length; i++) {
            if (i > 0) {
                time.append(',');
                max.append(',');
                min.append(',');
                sum.append(',');
            }
            time.append("\"2025-07-").append(String.format("%02d", 10 + i)).append("\"");
            max.append(firstTemp + i);
            min.append(firstTemp - 8 + i);
            sum.append(rain[i]);
        }
        return "{\"daily\":{\"time\":[" + time + "],\"temperature_2m_max\":[" + max + "],\"temperature_2m_min\":[" + min
                + "],\"precipitation_sum\":[" + sum + "]}}";
    }

    @Test
    void mitteltDieGleichenTageDerLetztenJahre() {
        Sut sut = sut();
        sut.client().answer(year(25, 0.0, 2.5, 0.2)).answer(year(27, 1.2, 0.0, 3.0)).answer(year(26, 0.0, 0.0, 9.0));

        ClimateService.Result result = sut.service().normals(37.0, -8.0, START, START.plusDays(2));

        assertThat(result.start()).isEqualTo(START);
        assertThat(result.end()).isEqualTo(START.plusDays(2));
        assertThat(result.totalDays()).isEqualTo(3);
        assertThat(result.years()).isEqualTo(3);
        // 9 Tage: Maxima (25,26,27)+(27,28,29)+(26,27,28) → 27,0; Minima 19,0; Regentage 4 von 9 → 4/9*3 = 1,33 pro Zeitraum
        assertThat(result.avgMaxC()).isCloseTo(27.0, within(1e-9));
        assertThat(result.avgMinC()).isCloseTo(19.0, within(1e-9));
        assertThat(result.rainyDays()).isCloseTo(4.0 / 9 * 3, within(1e-9));
        assertThat(result.fetchedAt()).isEqualTo(NOW);
        assertThat(sut.client().queries).hasSize(3);
        assertThat(sut.client().queries.getFirst()).containsEntry("start_date", LocalDate.of(2026, 7, 10))
                .containsEntry("end_date", LocalDate.of(2026, 7, 12));
        assertThat(sut.client().queries.get(2)).containsEntry("start_date", LocalDate.of(2024, 7, 10));
    }

    @Test
    void laengereZeitraeumeWerdenAuf21TageBegrenzt() {
        Sut sut = sut();
        sut.client().answer(year(25, 0.0)).answer(year(25, 0.0)).answer(year(25, 0.0));

        ClimateService.Result result = sut.service().normals(37.0, -8.0, START, START.plusDays(40));

        assertThat(result.totalDays()).isEqualTo(ClimateService.MAX_WINDOW_DAYS);
        assertThat(result.end()).isEqualTo(START.plusDays(20));
    }

    @Test
    void einFehlendesJahrUndLueckenWerdenUebersprungen() {
        Sut sut = sut();
        sut.client().answer("{\"daily\":{\"time\":[\"2025-07-10\",\"2025-07-11\"],\"temperature_2m_max\":[30.0,null],\"temperature_2m_min\":[20.0,19.0],\"precipitation_sum\":[0.0,0.0]}}")
                .fail()
                .answer(year(20, 5.0));

        ClimateService.Result result = sut.service().normals(37.0, -8.0, START, START);

        assertThat(result.years()).isEqualTo(2);
        assertThat(result.avgMaxC()).isEqualTo(25.0);
        assertThat(result.avgMinC()).isEqualTo(16.0);
        assertThat(result.rainyDays()).isEqualTo(0.5);
    }

    @Test
    void ohneJedeAntwortGiltDerDienstAlsNichtErreichbar() {
        Sut sut = sut();
        sut.client().fail().fail().fail();

        assertThatThrownBy(() -> sut.service().normals(37.0, -8.0, START, START))
                .isInstanceOf(WeatherUnavailableException.class)
                .hasMessageContaining("Klimawerte nicht verfügbar");
    }

    @Test
    void klimaWirdEinTagLangWiederverwendet() {
        Sut sut = sut();
        sut.client().answer(year(25, 0.0)).answer(year(25, 0.0)).answer(year(25, 0.0));
        sut.service().normals(37.0, -8.0, START, START);

        sut.clock().advance(java.time.Duration.ofHours(23));
        sut.service().normals(37.0, -8.0, START, START);
        assertThat(sut.client().queries).hasSize(3);

        sut.clock().advance(java.time.Duration.ofHours(2));
        sut.client().answer(year(25, 0.0)).answer(year(25, 0.0)).answer(year(25, 0.0));
        sut.service().normals(37.0, -8.0, START, START);
        assertThat(sut.client().queries).hasSize(6);
    }

    @Test
    void gleichzeitigeAnfragenFuerDenselbenOrtLadenNurEinmal() throws Exception {
        Sut sut = sut();
        sut.client().answer(year(25, 0.0)).answer(year(25, 0.0)).answer(year(25, 0.0));
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            List<java.util.concurrent.Future<ClimateService.Result>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(pool.submit(() -> sut.service().normals(37.0, -8.0, START, START)));
            }
            for (var result : results) {
                assertThat(result.get(10, java.util.concurrent.TimeUnit.SECONDS).years()).isEqualTo(3);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(sut.client().queries).as("drei Archivjahre, nicht 8 mal drei").hasSize(3);
    }

    @Test
    void ungueltigeEingabenWerdenAbgewiesen() {
        Sut sut = sut();

        assertThatThrownBy(() -> sut.service().normals(37.0, 200.0, START, START))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Koordinaten");
        assertThatThrownBy(() -> sut.service().normals(37.0, -8.0, START.plusDays(1), START))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Zeitraum");
        assertThat(sut.client().queries).isEmpty();
    }
}
