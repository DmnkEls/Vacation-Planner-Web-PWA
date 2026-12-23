package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Hinweise und Pflichtangaben der Prüfansicht. */
class BookingDraftRulesTest {

    private static final LocalDate READ_ON = LocalDate.of(2026, 12, 23);
    private static final LocalDate DAY = LocalDate.of(2027, 5, 14);
    private static final String TEXT = "Reiseplan, Buchungscode H8LB3C\nHB 4410 14.05.2027 Düsseldorf (DUS) - Palma (PMI) 06:15 08:35";

    private static BookingDraft.Flight flight(String number, LocalTime from, LocalTime to) {
        return new BookingDraft.Flight(number, "DUS", "PMI", DAY, from, null, to);
    }

    private static BookingDraft draft(String reference, BookingDraft.Flight... flights) {
        return new BookingDraft(List.of(flights), null, null, null, reference);
    }

    private static List<BookingDraftRules.Hint> hints(BookingDraft d, String text) {
        return BookingDraftRules.hints(BookingDraftRules.withArrivalDates(d), text, READ_ON);
    }

    @Test
    void nichtsAuffaelligesOhneHinweis() {
        assertThat(hints(draft("H8LB3C", flight("HB 4410", LocalTime.of(6, 15), LocalTime.of(8, 35))), TEXT)).isEmpty();
    }

    @Test
    void nenntDenGrundAnDerAngabe() {
        assertThat(hints(draft("HB4410", flight("HB 4410", LocalTime.of(6, 15), LocalTime.of(8, 35))), TEXT))
                .containsExactly(new BookingDraftRules.Hint("reference", "Gleich wie die Flugnummer"));
        assertThat(hints(draft("ZZ999", flight(null, LocalTime.of(23, 15), LocalTime.of(1, 35))), TEXT))
                .extracting(BookingDraftRules.Hint::field).containsExactly("flights.0.number", "flights.0.arrivalDate", "reference");
    }

    @Test
    void meldetDoppelteNummernVergangenesUndGanzeBelege() {
        BookingDraft.Flight f = flight("HB 4410", LocalTime.of(6, 15), LocalTime.of(8, 35));
        assertThat(hints(draft("H8LB3C", f, f), TEXT)).extracting(BookingDraftRules.Hint::message)
                .containsExactly("Gleiche Flugnummer wie Flug 1");
        assertThat(BookingDraftRules.hints(BookingDraftRules.withArrivalDates(draft("H8LB3C", f)), TEXT, DAY.plusDays(1)))
                .extracting(BookingDraftRules.Hint::message).containsExactly("Liegt in der Vergangenheit");
        assertThat(hints(draft("H8LB3C", f), TEXT + " Flug storniert " + "x".repeat(BookingReader.MAX_TEXT)))
                .extracting(BookingDraftRules.Hint::field).containsExactly("", "");
    }

    @Test
    void ergaenztDasAnkunftsdatum() {
        BookingDraft d = BookingDraftRules.withArrivalDates(draft(null, flight(null, LocalTime.of(23, 15), LocalTime.of(1, 35)),
                flight(null, LocalTime.of(6, 15), LocalTime.of(8, 35))));

        assertThat(d.flights()).extracting(BookingDraft.Flight::arrivalDate).containsExactly(DAY.plusDays(1), DAY);
    }

    @Test
    void raeumtEingabenAuf() {
        BookingDraft d = BookingDraftRules.requireComplete(new BookingDraft(List.of(new BookingDraft.Flight(" ", " dus", "PMI", DAY,
                LocalTime.of(6, 15), null, LocalTime.of(8, 35))), null, null, null, ""));

        assertThat(d.flights().get(0).from()).isEqualTo("DUS");
        assertThat(d.flights().get(0).number()).isNull();
        assertThat(d.reference()).isNull();
    }

    @Test
    void sagtWasFehlt() {
        assertThatThrownBy(() -> BookingDraftRules.requireComplete(draft("X"))).hasMessageContaining("keine Buchung");
        assertThatThrownBy(() -> BookingDraftRules.requireComplete(draft(null, flight("HB 1", null, LocalTime.of(8, 35)))))
                .hasMessage("Flug 1: Abflugzeit fehlt.");
        assertThatThrownBy(() -> BookingDraftRules.requireComplete(draft(null, new BookingDraft.Flight(null, "Düsseldorf", "PMI", DAY,
                LocalTime.of(6, 15), null, LocalTime.of(8, 35))))).hasMessageContaining("drei Buchstaben");
        assertThatThrownBy(() -> BookingDraftRules.requireComplete(new BookingDraft(List.of(), new BookingDraft.Stay("Hotel", null, DAY,
                null, DAY, null, null, null), null, null, null))).hasMessageContaining("Abreise liegt nicht nach");
    }
}
