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
        String longText = TEXT + " Flug storniert\n" + "Flug HB %d am 03.06.2027 um 06:15 Uhr ab DUS\n".repeat(200);
        for (int i = 0; i < 200; i++) {
            longText = longText.replaceFirst("%d", String.valueOf(1000 + i));
        }
        assertThat(hints(draft("H8LB3C", f), longText)).extracting(BookingDraftRules.Hint::message)
                .anyMatch(m -> m.startsWith("Im Beleg steht etwas von einer Änderung"))
                .anyMatch(m -> m.startsWith("Der Beleg ist lang"));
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

    @Test
    void zeigtLueckenStattZuRaten() {
        BookingDraft d = new BookingDraft(List.of(new BookingDraft.Flight("HB 4410", "DUS", null, DAY, LocalTime.of(6, 15), null, null)), null, null, null, "H8LB3C");
        assertThat(hints(d, TEXT)).containsExactly(new BookingDraftRules.Hint("flights.0.to", "Flughafen nicht eindeutig, bitte ergänzen"),
                new BookingDraftRules.Hint("flights.0.arrivalTime", BookingDraftRules.MISSING));
    }

    /** „FRAU“ ist kein Beleg für den Flughafen FRA. */
    @Test
    void codeZaehltNurAlsGanzesWort() {
        assertThat(AirportNames.hasCode("FRAU MUSTER, Flug ab Frankfurt", "FRA")).isFalse();
        assertThat(AirportNames.hasCode("Frankfurt (FRA)", "FRA")).isTrue();
        assertThat(AirportNames.placeIn("FRAU MUSTER\nFrankfurt - Palma de\nMallorca", "PMI")).contains("Palma de Mallorca");
        assertThat(AirportNames.placeIn("Frankfurt (FRA)", "FRA")).as("der Code steht selbst da").isEmpty();
        assertThat(AirportNames.placeIn("München – Köln/Bonn", "CGN")).contains("Köln/Bonn");
        assertThat(AirportNames.placeIn("Berlin", "PMI")).isEmpty();
    }

    @Test
    void nenntAbgeleiteteFlughaefen() {
        assertThat(hints(draft("H8LB3C", flight("HB 4410", LocalTime.of(6, 15), LocalTime.of(8, 35))), TEXT.replace(" (PMI)", " de Mallorca").replace(" (DUS)", "")))
                .extracting(BookingDraftRules.Hint::field, BookingDraftRules.Hint::message)
                .contains(org.assertj.core.groups.Tuple.tuple("flights.0.from", "Aus dem Ortsnamen im Beleg abgeleitet"));
    }

    @Test
    void prueftAufenthaltAnNaechtenUndWochentag() {
        String text = "Hotel Seeblick, Buchungsnummer SB-20713\nAnreise: Mo., 14.05.2027\nAbreise: Mo., 17.05.2027\n4 Nächte";
        BookingDraft.Stay stay = new BookingDraft.Stay("Hotel Seeblick", null, DAY, null, DAY.plusDays(3), null, null, null);
        assertThat(hints(new BookingDraft(List.of(), stay, null, null, "SB-20713"), text)).as("Flug über Nacht: eine Nacht weniger ist in Ordnung")
                .containsExactly(new BookingDraftRules.Hint("stay.checkInDate", "Der Wochentag im Beleg passt nicht zu diesem Datum"));
        assertThat(hints(new BookingDraft(List.of(), stay, null, null, "SB-20713"), text.replace("4 Nächte", "1 Nacht")))
                .contains(new BookingDraftRules.Hint("stay.checkOutDate", "Im Beleg steht 1 Nacht, das sind 3"));
        assertThat(BookingDraftRules.nights("7 Nächte, 1 Nacht, 3 nights, 2,5 Nächte")).containsExactly(7L, 1L, 3L);
    }

    @Test
    void ankunftAusDemBelegIstKeineAnnahme() {
        BookingDraft d = new BookingDraft(List.of(new BookingDraft.Flight("HB 4410", "DUS", "PMI", DAY, LocalTime.of(23, 15), DAY.plusDays(1), LocalTime.of(1, 35))),
                null, null, null, "H8LB3C");
        assertThat(hints(d, TEXT)).extracting(BookingDraftRules.Hint::message).containsExactly("Ankunft am nächsten Tag angenommen");
        assertThat(hints(d, TEXT + "\nAnkunft 15.05.2027")).isEmpty();
    }
}
