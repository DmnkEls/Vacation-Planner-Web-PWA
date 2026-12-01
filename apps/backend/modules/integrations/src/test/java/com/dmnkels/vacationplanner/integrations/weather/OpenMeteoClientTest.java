package com.dmnkels.vacationplanner.integrations.weather;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Open-Meteo-Aufrufe: GET mit User-Agent, Vorhersage und Archiv getrennt, Fehler als WeatherUnavailableException. */
class OpenMeteoClientTest {

    private static final String FORECAST = "https://api.test";
    private static final String ARCHIVE = "https://archive.test";
    private static final String USER_AGENT = "vacation-planner/test";

    private record Sut(OpenMeteoClient client, MockRestServiceServer server) {
    }

    private static Sut sut() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new Sut(new OpenMeteoClient(URI.create(FORECAST), URI.create(ARCHIVE), USER_AGENT, builder), server);
    }

    @Test
    void vorhersageGehtAnDenVorhersageServerMitUserAgent() {
        Sut sut = sut();
        sut.server().expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(FORECAST + "/v1/forecast?latitude=37.1187&longitude=-8.5186&timezone=auto&daily=weather_code"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("User-Agent", USER_AGENT))
                .andRespond(withSuccess("{\"daily\":{}}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().forecast(37.1187, -8.5186, Map.of("daily", "weather_code"))).isEqualTo("{\"daily\":{}}");
        sut.server().verify();
    }

    @Test
    void archivGehtAnDenArchivServerMitDatum() {
        Sut sut = sut();
        sut.server().expect(request -> {
            assertThat(request.getURI().toString()).startsWith(ARCHIVE + "/v1/archive?");
            assertThat(UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().toSingleValueMap())
                    .containsEntry("latitude", "60.392")
                    .containsEntry("longitude", "5.322")
                    .containsEntry("timezone", "auto")
                    .containsEntry("daily", "temperature_2m_max")
                    .containsEntry("start_date", "2025-07-01")
                    .containsEntry("end_date", "2025-07-03");
        }).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().archive(60.392, 5.322, Map.of("daily", "temperature_2m_max", "start_date", "2025-07-01", "end_date", "2025-07-03")))
                .isEqualTo("{}");
        sut.server().verify();
    }

    @Test
    void nachDreiFehlversuchenGiltDerDienstAlsNichtErreichbar() {
        Sut sut = sut();
        sut.server().expect(ExpectedCount.times(3),
                        org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(FORECAST + "/v1/forecast?latitude=1.0&longitude=2.0&timezone=auto&daily=weather_code"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> sut.client().forecast(1.0, 2.0, Map.of("daily", "weather_code")))
                .isInstanceOf(WeatherUnavailableException.class)
                .hasMessageContaining("nicht erreichbar");
        sut.server().verify();
    }

    @Test
    void offenerCircuitBreakerBlocktOhneNetzaufruf() {
        Sut sut = sut();
        sut.client().breaker(OpenMeteoClient.Server.FORECAST).transitionToOpenState();

        assertThatThrownBy(() -> sut.client().forecast(1.0, 2.0, Map.of("daily", "weather_code")))
                .isInstanceOf(WeatherUnavailableException.class)
                .hasMessageContaining("CircuitBreaker offen");
        sut.server().verify();
    }
}
