package com.dmnkels.vacationplanner.integrations.flights;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OagFlightClientTest {

    private static final String KEY = "geheimer-test-schluessel-0123456789";
    private static final FlightNumbers.Parsed LH400 = new FlightNumbers.Parsed("LH", "400");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private OagFlightClient client(String key) {
        return new OagFlightClient(key, URI.create("https://api.oag.test/flight-instances/"), "test-agent", builder, new ObjectMapper());
    }

    private static String fixture() throws Exception {
        try (var in = OagFlightClientTest.class.getResourceAsStream("/flights/oag-lh400.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void ohneSchluesselNichtVerfuegbarUndKeineAnfrage() {
        OagFlightClient c = client("  ");

        assertThat(c.available()).isFalse();
        assertThatThrownBy(() -> c.lookup(LH400, DAY, "FRA", "JFK")).isInstanceOf(FlightStatusSource.FlightLookupException.class);
        server.verify();
    }

    @Test
    void fragtMitSchluesselImHeaderUndDenPflichtparameternAb() throws Exception {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://api.oag.test/flight-instances/")))
                .andExpect(method(org.springframework.http.HttpMethod.GET))
                .andExpect(header("Subscription-Key", KEY))
                .andExpect(queryParam("CarrierCode", "LH"))
                .andExpect(queryParam("FlightNumber", "400"))
                .andExpect(queryParam("DepartureDateTime", "2026-12-08/2026-12-08"))
                .andExpect(queryParam("CodeType", "IATA"))
                .andExpect(queryParam("Content", "Status"))
                .andRespond(withSuccess(fixture(), MediaType.APPLICATION_JSON));

        FlightStatus status = client(KEY).lookup(LH400, DAY, "FRA", "JFK").orElseThrow();

        assertThat(status.state()).isEqualTo("InAir");
        assertThat(status.departureGate()).isEqualTo("Z16");
        server.verify();
    }

    @Test
    void zweiHundertMitLeererListeIstKeinFehler() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://api.oag.test/")))
                .andRespond(withSuccess("{\"data\":[],\"paging\":{\"totalCount\":0}}", MediaType.APPLICATION_JSON));

        assertThat(client(KEY).lookup(LH400, DAY, "FRA", "JFK")).isEmpty();
    }

    @Test
    void zuvieleAnfragenWerdenAlsSolcheGemeldet() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://api.oag.test/")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> client(KEY).lookup(LH400, DAY, "FRA", "JFK"))
                .isInstanceOfSatisfying(FlightStatusSource.FlightLookupException.class, e -> {
                    assertThat(e.rateLimited()).isTrue();
                    assertThat(e.getMessage()).contains("429").doesNotContain(KEY);
                });
    }

    @Test
    void serverfehlerUndHtmlSindAusfaelleOhneSchluesselInDerMeldung() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://api.oag.test/")))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("Falscher Schlüssel " + KEY));
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://api.oag.test/")))
                .andRespond(withSuccess("<html>Wartung</html>", MediaType.TEXT_HTML));
        OagFlightClient c = client(KEY);

        assertThatThrownBy(() -> c.lookup(LH400, DAY, "FRA", "JFK"))
                .isInstanceOfSatisfying(FlightStatusSource.FlightLookupException.class, e -> {
                    assertThat(e.rateLimited()).isFalse();
                    assertThat(e.getMessage()).contains("401").doesNotContain(KEY);
                });
        assertThatThrownBy(() -> c.lookup(LH400, DAY, "FRA", "JFK"))
                .isInstanceOf(FlightStatusSource.FlightLookupException.class)
                .hasMessageContaining("JSON");
    }
}
