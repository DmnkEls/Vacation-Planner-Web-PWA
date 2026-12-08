package com.dmnkels.vacationplanner.integrations.flights;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prüft den Parser an einer echten Antwort von OAG (LH 400 Frankfurt → New York, 8.12.2026, Flug in der Luft); die
 * Datei {@code flights/oag-lh400.json} ist diese Antwort, unverändert bis auf die Einrückung.
 */
class OagResponseParserTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);

    private static JsonNode fixture() throws IOException {
        try (InputStream in = OagResponseParserTest.class.getResourceAsStream("/flights/oag-lh400.json")) {
            return JSON.readTree(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    @Test
    void liestPlanEchteUndErwarteteZeitenDerEchtenAntwort() throws IOException {
        FlightStatus status = OagResponseParser.parse(fixture(), "FRA", "JFK", DAY).orElseThrow();

        assertThat(status.state()).isEqualTo("InAir");
        assertThat(status.cancelled()).isFalse();
        assertThat(status.diverted()).isFalse();
        assertThat(status.departed()).isTrue();
        assertThat(status.arrived()).isFalse();
        // Plan: Ortszeit am Flughafen
        assertThat(status.scheduledDeparture()).isEqualTo(LocalDateTime.of(2026, 12, 8, 11, 0));
        assertThat(status.scheduledArrival()).isEqualTo(LocalDateTime.of(2026, 12, 8, 13, 35));
        // tatsächlicher Abflug (Gate): 11:15 in Frankfurt; geschätzte Ankunft 13:53 in New York
        assertThat(status.expectedDeparture()).isEqualTo(OffsetDateTime.parse("2026-12-08T11:15:00+01:00"));
        assertThat(status.expectedArrival()).isEqualTo(OffsetDateTime.parse("2026-12-08T13:53:00-05:00"));
        assertThat(status.departureGate()).isEqualTo("Z16");
        assertThat(status.departureTerminal()).isEqualTo("1");
        assertThat(status.arrivalTerminal()).isEqualTo("1");
    }

    @Test
    void gibtNichtsZurueckWennStreckeNichtPasst() throws IOException {
        assertThat(OagResponseParser.parse(fixture(), "FRA", "LHR", DAY)).isEmpty();
        assertThat(OagResponseParser.parse(fixture(), "MUC", "JFK", DAY)).isEmpty();
    }

    @Test
    void leereAntwortGibtNichts() {
        assertThat(OagResponseParser.parse(JSON.readTree("{\"data\":[],\"paging\":{\"totalCount\":0}}"), "FRA", "JFK", DAY)).isEmpty();
    }

    @Test
    void ohneStatusdetailsBleibtDerFlugplan() {
        JsonNode root = JSON.readTree("""
                {"data":[{"departure":{"airport":{"iata":"FRA"},"terminal":"1","date":{"local":"2027-01-18"},"time":{"local":"11:20"}},
                          "arrival":{"airport":{"iata":"NRT"},"terminal":"2","date":{"local":"2027-01-19"},"time":{"local":"09:05"}}}]}
                """);

        FlightStatus status = OagResponseParser.parse(root, "FRA", "NRT", LocalDate.of(2027, 1, 18)).orElseThrow();

        assertThat(status.state()).isNull();
        assertThat(status.scheduledDeparture()).isEqualTo(LocalDateTime.of(2027, 1, 18, 11, 20));
        assertThat(status.expectedDeparture()).isNull();
        assertThat(status.departureTerminal()).isEqualTo("1");
        assertThat(status.arrivalTerminal()).isEqualTo("2");
    }

    /** Das Wort für „ausgefallen“ ist nicht belegt (keine echte Antwort); erkannt wird es an „cancel“. */
    @Test
    void erkenntAusfallUndUmleitungAmStatuswort() {
        String template = """
                {"data":[{"departure":{"airport":{"iata":"FRA"},"date":{"local":"2027-01-18"},"time":{"local":"11:20"}},
                          "arrival":{"airport":{"iata":"NRT"},"date":{"local":"2027-01-19"},"time":{"local":"09:05"}},
                          "statusDetails":[{"state":"%s"}]}]}
                """;
        LocalDate day = LocalDate.of(2027, 1, 18);

        assertThat(OagResponseParser.parse(JSON.readTree(template.formatted("Cancelled")), "FRA", "NRT", day).orElseThrow().cancelled()).isTrue();
        assertThat(OagResponseParser.parse(JSON.readTree(template.formatted("Diverted")), "FRA", "NRT", day).orElseThrow().diverted()).isTrue();
        assertThat(OagResponseParser.parse(JSON.readTree(template.formatted("OutGate")), "FRA", "NRT", day).orElseThrow().cancelled()).isFalse();
    }

    @Test
    void waehltBeiMehrerenTagenDenPassendenAbflugtag() {
        JsonNode root = JSON.readTree("""
                {"data":[
                  {"departure":{"airport":{"iata":"FRA"},"date":{"local":"2027-01-17"},"time":{"local":"11:20"}},"arrival":{"airport":{"iata":"NRT"},"date":{"local":"2027-01-18"},"time":{"local":"09:05"}}},
                  {"departure":{"airport":{"iata":"FRA"},"date":{"local":"2027-01-18"},"time":{"local":"11:25"}},"arrival":{"airport":{"iata":"NRT"},"date":{"local":"2027-01-19"},"time":{"local":"09:10"}}}
                ]}
                """);

        FlightStatus status = OagResponseParser.parse(root, "FRA", "NRT", LocalDate.of(2027, 1, 18)).orElseThrow();

        assertThat(status.scheduledDeparture()).isEqualTo(LocalDateTime.of(2027, 1, 18, 11, 25));
    }
}
