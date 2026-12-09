package com.dmnkels.vacationplanner.integrations.restaurants;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Overpass-Aufruf: POST mit User-Agent, Ausweich-Server nur nach einem Fehler der Haupt-Instanz. */
class HttpOverpassClientTest {

    private static final String PRIMARY = "https://overpass.example/api/interpreter";
    private static final String FALLBACK = "https://mirror.example/api/interpreter";

    private record Sut(HttpOverpassClient client, MockRestServiceServer server) {
    }

    private static Sut sut(String fallback) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new Sut(new HttpOverpassClient(URI.create(PRIMARY), fallback == null ? null : URI.create(fallback),
                "vacation-planner/test", builder), server);
    }

    @Test
    void fragtMitUserAgentUndKodierterAbfrage() {
        Sut sut = sut(null);
        sut.server().expect(requestTo(PRIMARY))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("User-Agent", "vacation-planner/test"))
                .andExpect(request -> {
                    String form = request.getBody().toString();
                    String query = URLDecoder.decode(form, StandardCharsets.UTF_8);
                    assertThat(form).startsWith("data=");
                    assertThat(query).contains("[out:json]").contains("(around:1000,38.716700,-9.133300)")
                            .contains("restaurant|fast_food|cafe").contains("out center");
                })
                .andRespond(withSuccess("{\"elements\":[]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchFood(38.7167, -9.1333, 1000)).isEqualTo("{\"elements\":[]}");
        sut.server().verify();
    }

    @Test
    void orteFuerAktivitaetenFragenMuseenParksUndCoAb() {
        Sut sut = sut(null);
        sut.server().expect(requestTo(PRIMARY))
                .andExpect(request -> {
                    String query = URLDecoder.decode(request.getBody().toString(), StandardCharsets.UTF_8);
                    assertThat(query).contains("museum|gallery").contains("viewpoint").contains("place_of_worship")
                            .contains("(around:2000,38.716700,-9.133300)").contains("out center");
                    assertThat(query).doesNotContain("%1$");
                })
                .andRespond(withSuccess("{\"elements\":[]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchSights(38.7167, -9.1333, 2000)).isEqualTo("{\"elements\":[]}");
        sut.server().verify();
    }

    @Test
    void nachFehlerDerHauptInstanzKommtDieAusweichInstanz() {
        Sut sut = sut(FALLBACK);
        sut.server().expect(requestTo(PRIMARY)).andRespond(withServerError());
        sut.server().expect(requestTo(FALLBACK))
                .andExpect(header("User-Agent", "vacation-planner/test"))
                .andRespond(withSuccess("{\"elements\":[1]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchFood(50.0, 8.0, 500)).isEqualTo("{\"elements\":[1]}");
        sut.server().verify();
    }

    @Test
    void ohneAusweichInstanzKommtDerFehlerDurch() {
        Sut sut = sut(null);
        sut.server().expect(requestTo(PRIMARY)).andRespond(withServerError());

        assertThatThrownBy(() -> sut.client().fetchFood(50.0, 8.0, 500)).isInstanceOf(RestClientResponseException.class);
        sut.server().verify();
    }

    @Test
    void leereAusweichUrlBedeutetKeine() {
        assertThat(new HttpOverpassClient(PRIMARY, "   ", "vacation-planner/test").hasFallback()).isFalse();
        assertThat(new HttpOverpassClient(PRIMARY, FALLBACK, "vacation-planner/test").hasFallback()).isTrue();
    }

    @Test
    void ausgelastetHeisstKurzWartenUndNochEinmalVersuchen() {
        Sut sut = sut(FALLBACK);
        sut.client().backoff = java.time.Duration.ZERO;
        sut.server().expect(requestTo(PRIMARY)).andRespond(withStatus(org.springframework.http.HttpStatus.BAD_GATEWAY));
        sut.server().expect(requestTo(PRIMARY)).andRespond(withSuccess("{\"elements\":[2]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchFood(50.0, 8.0, 500)).isEqualTo("{\"elements\":[2]}");
        sut.server().verify();
    }

    @Test
    void zweimalAusgelastetDannAusweichInstanz() {
        Sut sut = sut(FALLBACK);
        sut.client().backoff = java.time.Duration.ZERO;
        sut.server().expect(requestTo(PRIMARY)).andRespond(withStatus(org.springframework.http.HttpStatus.GATEWAY_TIMEOUT));
        sut.server().expect(requestTo(PRIMARY)).andRespond(withStatus(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS));
        sut.server().expect(requestTo(FALLBACK)).andRespond(withSuccess("{\"elements\":[3]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchFood(50.0, 8.0, 500)).isEqualTo("{\"elements\":[3]}");
        sut.server().verify();
    }

    @Test
    void nachAusgelastetemAbrufFragtDerNaechsteAbrufWiederDieHauptInstanzZuerst() {
        Sut sut = sut(FALLBACK);
        sut.client().backoff = java.time.Duration.ZERO;
        sut.server().expect(requestTo(PRIMARY)).andRespond(withStatus(org.springframework.http.HttpStatus.BAD_GATEWAY));
        sut.server().expect(requestTo(PRIMARY)).andRespond(withSuccess("{\"elements\":[5]}", MediaType.APPLICATION_JSON));
        sut.server().expect(requestTo(PRIMARY)).andRespond(withSuccess("{\"elements\":[6]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchFood(50.0, 8.0, 500)).isEqualTo("{\"elements\":[5]}");
        assertThat(sut.client().fetchFood(50.0, 8.0, 500)).isEqualTo("{\"elements\":[6]}");
        sut.server().verify();
    }

    @Test
    void htmlFehlerseiteMitStatus200ZaehltAlsAusfall() {
        Sut sut = sut(FALLBACK);
        sut.client().backoff = java.time.Duration.ZERO;
        sut.server().expect(requestTo(PRIMARY)).andRespond(withSuccess("<html>runtime error: open64</html>", MediaType.TEXT_HTML));
        sut.server().expect(requestTo(PRIMARY)).andRespond(withSuccess("<html>runtime error: open64</html>", MediaType.TEXT_HTML));
        sut.server().expect(requestTo(FALLBACK)).andRespond(withSuccess("{\"elements\":[4]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchFood(38.7167, -9.1333, 1000)).isEqualTo("{\"elements\":[4]}");
        sut.server().verify();
    }
}
