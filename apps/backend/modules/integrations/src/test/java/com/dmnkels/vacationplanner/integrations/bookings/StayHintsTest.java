package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Regeln aus dem Beleg für Verpflegung, Ort und Kreuzfahrt – lieber nichts als etwas Falsches (#114). */
class StayHintsTest {

    @Test
    void erkenntVerpflegung() {
        assertThat(StayHints.board("Zimmer mit Frühstück inklusive")).isEqualTo("BREAKFAST");
        assertThat(StayHints.board("Breakfast included")).isEqualTo("BREAKFAST");
        assertThat(StayHints.board("Halbpension")).isEqualTo("HALF_BOARD");
        assertThat(StayHints.board("All Inclusive Paket")).isEqualTo("ALL_INCLUSIVE");
        assertThat(StayHints.board("Nur Übernachtung")).isEqualTo("NONE");
    }

    @Test
    void frueckstueckAusgeschlossenIstKeinFruehstueck() {
        assertThat(StayHints.board("Übernachtung ohne Frühstück")).isEqualTo("NONE");
    }

    @Test
    void schweigtSonst() {
        assertThat(StayHints.board("Doppelzimmer Meerblick")).isNull();
        assertThat(StayHints.board("Frühstück: 15 € pro Person")).isNull();
        assertThat(StayHints.board(null)).isNull();
    }

    @Test
    void ortAusDerAdresse() {
        assertThat(StayHints.town("Rua do Farol 12, 8400-453 Carvoeiro, Portugal")).isEqualTo("Carvoeiro");
        assertThat(StayHints.town("Hauptstr. 3, 10115 Berlin")).isEqualTo("Berlin");
        assertThat(StayHints.town("Calle Mayor 5")).isNull();
    }

    @Test
    void erkenntKreuzfahrt() {
        assertThat(StayHints.isCruise("Ihr Schiffspass MS Beispiel")).isTrue();
        assertThat(StayHints.isCruise("Di., 07.12.2027 Seetag")).isTrue();
        assertThat(StayHints.isCruise("Your cruise: 7 nights, balcony cabin")).isTrue();
        assertThat(StayHints.isCruise("Hotel Mar Azul")).isFalse();
        assertThat(StayHints.isCruise("Extra: Catamaran sunset cruise, 5 Aug 2027, 18:00")).as("zwei Stunden auf dem Boot").isFalse();
    }
}
