package com.dmnkels.vacationplanner.integrations.flights;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FlightNumbersTest {

    @Test
    void zerlegtGaengigeSchreibweisen() {
        assertThat(FlightNumbers.parse("LH 400")).contains(new FlightNumbers.Parsed("LH", "400"));
        assertThat(FlightNumbers.parse("lh0400")).contains(new FlightNumbers.Parsed("LH", "400"));
        assertThat(FlightNumbers.parse(" JL-408 ")).contains(new FlightNumbers.Parsed("JL", "408"));
        assertThat(FlightNumbers.parse("4U9525")).contains(new FlightNumbers.Parsed("4U", "9525"));
        assertThat(FlightNumbers.parse("U2 7")).contains(new FlightNumbers.Parsed("U2", "7"));
    }

    @Test
    void erkenntUngueltigeNummern() {
        assertThat(FlightNumbers.parse(null)).isEmpty();
        assertThat(FlightNumbers.parse("")).isEmpty();
        assertThat(FlightNumbers.parse("Lufthansa")).isEmpty();
        assertThat(FlightNumbers.parse("LH")).isEmpty();
        assertThat(FlightNumbers.parse("LH 0")).isEmpty();
        assertThat(FlightNumbers.parse("LH 12345")).isEmpty();
    }

    @Test
    void zeigtDieNummerMitLeerzeichen() {
        assertThat(FlightNumbers.parse("lh0400").orElseThrow().display()).isEqualTo("LH 400");
    }
}
