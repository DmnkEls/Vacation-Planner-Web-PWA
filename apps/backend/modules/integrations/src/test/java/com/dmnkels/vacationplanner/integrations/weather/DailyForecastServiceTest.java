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

/** Tagesvorhersage: ein Aufruf je Ort, 15 Minuten frisch, Aktualisieren umgeht den Cache, Ausfall liefert alte Werte. */
class DailyForecastServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);
    private static final Instant START = TODAY.atTime(10, 0).toInstant(ZoneOffset.UTC);
    private static final double LAT = 37.1187;
    private static final double LON = -8.5186;

    /** Open-Meteo, das skriptgesteuert antwortet: jede Antwort oder ein Ausfall, danach {@code exhausted}. */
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

        int calls() {
            return queries.size();
        }

        @Override
        public String forecast(double lat, double lon, Map<String, Object> query) {
            queries.add(query);
            Object next = answers.poll();
            if (next instanceof WeatherUnavailableException e) {
                throw e;
            }
            if (next == null) {
                throw new IllegalStateException("keine Antwort mehr skriptiert");
            }
            return (String) next;
        }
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

    private record Sut(DailyForecastService service, ScriptedClient client, MutableClock clock) {
    }

    private static Sut sut() {
        ScriptedClient client = new ScriptedClient();
        MutableClock clock = new MutableClock(START);
        return new Sut(new DailyForecastService(client, JSON, clock), client, clock);
    }

    /** Drei Tage Vorhersage (29.11.–1.12.), das letzte Feld fehlt → rainChance null. */
    private static String threeDays() {
        return """
                {"latitude":37.12,"longitude":-8.52,"timezone":"Europe/Lisbon","daily":{
                  "time":["2026-11-29","2026-11-30","2026-12-01"],
                  "weather_code":[1,61,0],
                  "temperature_2m_max":[18.2,16.5,17.9],
                  "temperature_2m_min":[11.0,12.3,10.4],
                  "precipitation_sum":[0.0,4.2,0.0],
                  "precipitation_probability_max":[5,80],
                  "wind_speed_10m_max":[12.5,20.1,9.9]}}
                """;
    }

    @Test
    void laedtDenGanzenZeitraumUndSchneidetDieGewuenschtenTageZu() {
        Sut sut = sut();
        sut.client().answer(threeDays());

        DailyForecastService.Result result = sut.service().daily(LAT, LON, TODAY, TODAY.plusDays(1), false);

        assertThat(result.status()).isEqualTo("ready");
        assertThat(result.stale()).isFalse();
        assertThat(result.hint()).isNull();
        assertThat(result.timezone()).isEqualTo("Europe/Lisbon");
        assertThat(result.fetchedAt()).isEqualTo(START);
        assertThat(result.horizonEnd()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(result.days()).hasSize(2);
        assertThat(result.days().getFirst()).isEqualTo(new DailyForecastService.Day(TODAY, 1, 18.2, 11.0, 0.0, 5, 12.5, List.of()));
        assertThat(result.days().get(1).rainChance()).isEqualTo(80);
        assertThat(sut.client().queries.getFirst()).containsEntry("daily", DailyForecastService.DAILY)
                .containsEntry("hourly", DailyForecastService.HOURLY);
    }

    @Test
    void fasstStundenwerteZuMorgensMittagsAbendsZusammen() {
        Sut sut = sut();
        sut.client().answer("""
                {"latitude":37.12,"longitude":-8.52,"timezone":"Europe/Lisbon","daily":{
                  "time":["2026-11-29"],"weather_code":[61],"temperature_2m_max":[18.0],"temperature_2m_min":[10.0],
                  "precipitation_sum":[3.0],"precipitation_probability_max":[70],"wind_speed_10m_max":[10.0]},
                 "hourly":{
                  "time":["2026-11-29T05:00","2026-11-29T07:00","2026-11-29T09:00","2026-11-29T12:00","2026-11-29T15:00","2026-11-29T18:00","2026-11-29T21:00","2026-11-29T23:00"],
                  "temperature_2m":[8.0,11.0,13.0,17.0,18.0,14.0,null,9.0],
                  "weather_code":[0,1,2,3,61,0,1,0],
                  "precipitation_probability":[0,10,20,40,70,5,0,0]}}
                """);

        DailyForecastService.Day day = sut.service().daily(LAT, LON, TODAY, TODAY, false).days().getFirst();

        assertThat(day.parts()).containsExactly(
                new DailyForecastService.Part("MORNING", 12.0, 2, 20),
                new DailyForecastService.Part("MIDDAY", 17.5, 61, 70),
                new DailyForecastService.Part("EVENING", 14.0, 1, 5));
    }

    @Test
    void fehlendeEinzelwerteBleibenLeer() {
        Sut sut = sut();
        sut.client().answer(threeDays());

        DailyForecastService.Result result = sut.service().daily(LAT, LON, TODAY.plusDays(2), TODAY.plusDays(2), false);

        assertThat(result.days()).hasSize(1);
        DailyForecastService.Day day = result.days().getFirst();
        assertThat(day.rainChance()).isNull();
        assertThat(day.maxTempC()).isEqualTo(17.9);
    }

    @Test
    void innerhalbVon15MinutenKommtDieAntwortAusDemCache() {
        Sut sut = sut();
        sut.client().answer(threeDays());
        sut.service().daily(LAT, LON, TODAY, TODAY, false);

        sut.clock().advance(java.time.Duration.ofMinutes(14));
        DailyForecastService.Result second = sut.service().daily(LAT, LON, TODAY, TODAY, false);

        assertThat(second.fetchedAt()).isEqualTo(START);
        assertThat(sut.client().calls()).isEqualTo(1);

        sut.clock().advance(java.time.Duration.ofMinutes(2));
        sut.client().answer(threeDays());
        sut.service().daily(LAT, LON, TODAY, TODAY, false);
        assertThat(sut.client().calls()).isEqualTo(2);
    }

    @Test
    void aktualisierenUmgehtDenCache() {
        Sut sut = sut();
        sut.client().answer(threeDays()).answer(threeDays());

        sut.service().daily(LAT, LON, TODAY, TODAY, false);
        DailyForecastService.Result refreshed = sut.service().daily(LAT, LON, TODAY, TODAY, true);

        assertThat(sut.client().calls()).isEqualTo(2);
        assertThat(refreshed.stale()).isFalse();
        assertThat(refreshed.fetchedAt()).isEqualTo(START);
    }

    @Test
    void istDerDienstAusFailenBleibenDieLetztenWerteMitHinweisStehen() {
        Sut sut = sut();
        sut.client().answer(threeDays()).fail();
        sut.service().daily(LAT, LON, TODAY, TODAY, false);

        sut.clock().advance(java.time.Duration.ofHours(2));
        DailyForecastService.Result stale = sut.service().daily(LAT, LON, TODAY, TODAY, false);

        assertThat(stale.stale()).isTrue();
        assertThat(stale.hint()).isEqualTo(DailyForecastService.STALE_HINT);
        assertThat(stale.fetchedAt()).isEqualTo(START);
        assertThat(stale.days()).hasSize(1);
    }

    @Test
    void ohneCacheFuehrtEinAusfallZu503() {
        Sut sut = sut();
        sut.client().fail();

        assertThatThrownBy(() -> sut.service().daily(LAT, LON, TODAY, TODAY, false))
                .isInstanceOf(WeatherUnavailableException.class)
                .hasMessageContaining("nicht erreichbar");
    }

    @Test
    void leereAntwortIstEinAusfall() {
        Sut sut = sut();
        sut.client().answer("{\"daily\":{\"time\":[]}}");

        assertThatThrownBy(() -> sut.service().daily(LAT, LON, TODAY, TODAY, false))
                .isInstanceOf(WeatherUnavailableException.class);
    }

    @Test
    void ungueltigeEingabenWerdenAbgewiesen() {
        Sut sut = sut();

        assertThatThrownBy(() -> sut.service().daily(95, LON, TODAY, TODAY, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Koordinaten");
        assertThatThrownBy(() -> sut.service().daily(LAT, LON, TODAY.plusDays(1), TODAY, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Zeitraum ungültig");
        assertThatThrownBy(() -> sut.service().daily(LAT, LON, TODAY, TODAY.plusDays(400), false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("zu lang");
        assertThat(sut.client().calls()).isZero();
    }

    @Test
    void orteImSelbenRasterTeilenDenCache() {
        Sut sut = sut();
        sut.client().answer(threeDays());
        sut.service().daily(LAT, LON, TODAY, TODAY, false);
        sut.service().daily(LAT + 0.003, LON - 0.002, TODAY, TODAY, false);

        assertThat(sut.client().calls()).isEqualTo(1);
    }
}
