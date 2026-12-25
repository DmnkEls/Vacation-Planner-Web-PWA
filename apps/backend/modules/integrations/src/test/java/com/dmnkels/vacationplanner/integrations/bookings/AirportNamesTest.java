package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Flughafen aus dem Ortsnamen: nur, wenn der Name eindeutig ist. */
class AirportNamesTest {

    @Test
    void eindeutigerNameWirdZumCode() {
        assertThat(AirportNames.code("Frankfurt")).contains("FRA");
        assertThat(AirportNames.code("Köln/Bonn")).contains("CGN");
        assertThat(AirportNames.code("Flughafen Frankfurt am Main (Terminal 1)")).contains("FRA");
        assertThat(AirportNames.code("MÜNCHEN, Deutschland")).contains("MUC");
    }

    @Test
    void mehrdeutigesBleibtOffen() {
        assertThat(AirportNames.code("London")).isEmpty();
        assertThat(AirportNames.code("Dorf am See")).isEmpty();
        assertThat(AirportNames.code(" ")).isEmpty();
        assertThat(AirportNames.code(null)).isEmpty();
    }

    @Test
    void findetDenNamenNurAlsGanzesWort() {
        assertThat(AirportNames.nameIn("Hinflug Frankfurt – Mauritius", "MRU")).contains("mauritius");
        assertThat(AirportNames.nameIn("Frankfurter Allee 12", "FRA")).isEmpty();
    }

    @Test
    void jederNameHatEinenCode() {
        assertThat(AirportNames.all()).hasSizeGreaterThan(290).allSatisfy((name, code) -> {
            assertThat(name).isNotBlank();
            assertThat(code).matches("[A-Z]{3}");
        });
    }
}
