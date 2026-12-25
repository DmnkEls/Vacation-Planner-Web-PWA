package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Flüge aus dem Entwurf: Ankunftsdatum wird aus dem Abflug gerechnet, Hin- und Rückflug in die richtige Reihenfolge (#114). */
class BookingDraftSettleTest {

    static final LocalDate OUT = LocalDate.of(2027, 3, 18);
    static final LocalDate BACK = LocalDate.of(2027, 3, 28);

    @Test
    void verwirftFalschesAnkunftsdatum() {
        // Das Modell nannte für den Hinflug den 28.03. als Ankunft – tatsächlich kommt er am 18.03. an
        BookingDraft draft = new BookingDraft(List.of(
                new BookingDraft.Flight("LH 1172", "FRA", "LIS", OUT, LocalTime.of(8, 15), BACK, LocalTime.of(10, 50))),
                null, null, null, null);

        BookingDraft.Flight f = draft.settledFlights().flights().get(0);

        assertThat(f.arrivalDate()).isNull();
        assertThat(f.arrivalTime()).isEqualTo(LocalTime.of(10, 50));
    }

    @Test
    void rueckflugVorHinflugWirdUmgedreht() {
        BookingDraft draft = new BookingDraft(List.of(
                new BookingDraft.Flight("LH 1173", "LIS", "FRA", BACK, LocalTime.of(11, 30), null, LocalTime.of(14, 55)),
                new BookingDraft.Flight("LH 1172", "FRA", "LIS", OUT, LocalTime.of(8, 15), null, LocalTime.of(10, 50))),
                null, null, null, null);

        List<BookingDraft.Flight> flights = draft.settledFlights().flights();

        assertThat(flights).extracting(BookingDraft.Flight::number).containsExactly("LH 1172", "LH 1173");
    }

    @Test
    void hinflugBleibtStehen() {
        BookingDraft draft = new BookingDraft(List.of(
                new BookingDraft.Flight("LH 1172", "FRA", "LIS", OUT, LocalTime.of(8, 15), null, LocalTime.of(10, 50)),
                new BookingDraft.Flight("LH 1173", "LIS", "FRA", BACK, LocalTime.of(11, 30), null, LocalTime.of(14, 55))),
                null, null, null, null);

        assertThat(draft.settledFlights().flights()).extracting(BookingDraft.Flight::number)
                .containsExactly("LH 1172", "LH 1173");
    }

    @Test
    void behaeltEinePassendeAnkunft() {
        BookingDraft draft = new BookingDraft(List.of(
                new BookingDraft.Flight("HB 90", "LAX", "AKL", OUT, LocalTime.of(22, 30), OUT.plusDays(2), LocalTime.of(8, 15))), null, null, null, null);

        assertThat(draft.settledFlights().flights().getFirst().arrivalDate()).isEqualTo(OUT.plusDays(2));
    }

    @Test
    void kommtMitLueckenZurecht() {
        BookingDraft draft = new BookingDraft(List.of(new BookingDraft.Flight(null, null, "LIS", null, null, null, null),
                new BookingDraft.Flight(null, "LIS", null, BACK, null, null, null)), new BookingDraft.Stay(null, null, OUT, null, null, null, null, null), null, null, null);

        assertThat(draft.settledFlights().flights()).hasSize(2);
        assertThat(draft.firstDay()).isEqualTo(OUT);
        assertThat(draft.lastDay()).isEqualTo(BACK);
    }
}
