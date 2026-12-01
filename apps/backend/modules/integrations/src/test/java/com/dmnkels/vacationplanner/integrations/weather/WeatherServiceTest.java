package com.dmnkels.vacationplanner.integrations.weather;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Aktuelles Wetter: Werte aus der Antwort, 15-Minuten-Cache, ungültige Koordinaten. */
class WeatherServiceTest {

    private static final class ScriptedClient extends OpenMeteoClient {
        private final Deque<String> answers = new ArrayDeque<>();
        int calls;

        ScriptedClient() {
            super(URI.create("https://api.test"), URI.create("https://archive.test"), "test", org.springframework.web.client.RestClient.builder());
        }

        ScriptedClient answer(String json) {
            answers.add(json);
            return this;
        }

        @Override
        public String forecast(double lat, double lon, Map<String, Object> query) {
            calls++;
            return answers.poll();
        }
    }

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @Test
    void liestDasAktuelleWetterUndBedientSichDanachAusDemCache() {
        ScriptedClient client = new ScriptedClient().answer(
                "{\"latitude\":37.12,\"longitude\":-8.52,\"current\":{\"temperature_2m\":18.4,\"wind_speed_10m\":12.0,\"weather_code\":1}}");
        WeatherService service = new WeatherService(client, JSON);

        WeatherResponse first = service.current(37.1187, -8.5186);
        WeatherResponse second = service.current(37.1187, -8.5186);

        assertThat(first).isEqualTo(second);
        assertThat(first.current().temperature()).isEqualTo(18.4);
        assertThat(first.current().windspeed()).isEqualTo(12.0);
        assertThat(first.current().weathercode()).isEqualTo(1);
        assertThat(client.calls).isEqualTo(1);
    }

    @Test
    void ungültigeKoordinatenWerdenVorDemAufrufAbgewiesen() {
        WeatherService service = new WeatherService(new ScriptedClient(), JSON);

        assertThatThrownBy(() -> service.current(Double.NaN, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Koordinaten");
    }
}
