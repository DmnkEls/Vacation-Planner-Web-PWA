package com.dmnkels.vacationplanner.integrations.restaurants;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.springframework.http.MediaType;

/** Ortszeit via Open-Meteo: einmal geholt bleibt sie, Fehler oder „GMT“ gelten als unbekannt. */
class OpenMeteoTimeZoneLookupTest {

    private record Sut(OpenMeteoTimeZoneLookup lookup, MockRestServiceServer server) {
    }

    private static Sut sut() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.open-meteo.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new Sut(new OpenMeteoTimeZoneLookup(builder, "vacation-planner/test"), server);
    }

    @Test
    void liestDieOrtszeitzoneUndMerktSie() {
        Sut sut = sut();
        sut.server().expect(requestTo("https://api.open-meteo.com/v1/forecast?latitude=38.7167&longitude=-9.1333&timezone=auto&current=temperature_2m"))
                .andExpect(header("User-Agent", "vacation-planner/test"))
                .andRespond(withSuccess("{\"latitude\":38.72,\"longitude\":-9.12,\"timezone\":\"Europe/Lisbon\",\"current\":{\"temperature_2m\":18.2}}",
                        MediaType.APPLICATION_JSON));

        assertThat(sut.lookup().zoneFor(38.7167, -9.1333)).isEqualTo("Europe/Lisbon");
        // zweite Frage aus derselben Gitterzelle (~1 km): keine weitere Anfrage
        assertThat(sut.lookup().zoneFor(38.7169, -9.1331)).isEqualTo("Europe/Lisbon");
        sut.server().verify();
    }

    @Test
    void fehlerUndOhneZuordnungSindUnbekannt() {
        Sut sut = sut();
        sut.server().expect(requestTo("https://api.open-meteo.com/v1/forecast?latitude=0.0&longitude=-30.0&timezone=auto&current=temperature_2m"))
                .andRespond(withServerError());
        sut.server().expect(requestTo("https://api.open-meteo.com/v1/forecast?latitude=10.0&longitude=20.0&timezone=auto&current=temperature_2m"))
                .andRespond(withSuccess("{\"timezone\":\"GMT\"}", MediaType.APPLICATION_JSON));

        assertThat(sut.lookup().zoneFor(0, -30)).isNull();
        assertThat(sut.lookup().zoneFor(10, 20)).isNull();
        // beides bleibt gemerkt – kein dritter Aufruf
        assertThat(sut.lookup().zoneFor(0, -30)).isNull();
        assertThat(sut.lookup().zoneFor(10, 20)).isNull();
        sut.server().verify();
    }
}
