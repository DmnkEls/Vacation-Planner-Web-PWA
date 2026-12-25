package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Deine Buchung wurde storniert                              | Änderung oder Stornierung
            Your booking has been cancelled.                           | Änderung oder Stornierung
            Votre réservation a été annulée                            | Änderung oder Stornierung
            Su reserva se ha cancelado                                 | Änderung oder Stornierung
            La prenotazione è stata annullata                          | Änderung oder Stornierung
            A sua reserva foi cancelada. Pode reservar outra vez.      | Änderung oder Stornierung
            Du stehst auf der Warteliste                               | noch nicht fest gebucht
            Your request has not been confirmed yet                    | noch nicht fest gebucht
            Kann bis 24 Stunden vorher kostenlos storniert werden      |
            Bookings can be cancelled free of charge up to 24 h before |
            Billet non annulable, non remboursable                     |
            """)
    void warntBeiStornoUndWarteliste(String line, String hint) {
        assertThat(hints(draft("H8LB3C", flight("HB 4410", LocalTime.of(6, 15), LocalTime.of(8, 35))), TEXT + "\n" + line))
                .extracting(BookingDraftRules.Hint::message)
                .satisfies(m -> {
                    if (hint == null) {
                        assertThat(m).isEmpty();
                    } else {
                        assertThat(m).singleElement().asString().contains(hint);
                    }
                });
    }

    @Test
    void nenntTermineOhneEintrag() {
        BookingDraft hotel = new BookingDraft(List.of(), new BookingDraft.Stay("Haus am Meer", null, DAY, null, DAY.plusDays(5), null, null, null), null, null, null);
        String text = "Haus am Meer\nAnreise 14.05.2027 ab 15:00 Uhr, Abreise 19.05.2027 bis 11:00 Uhr\n";
        assertThat(BookingDraftRules.hints(hotel, text + "Segeltörn 16.05.2027, 09:30 – 12:00 Uhr\nKochkurs\nam 17.05.2027\n18:00 Uhr", READ_ON)).filteredOn(h -> h.field().isEmpty())
                .containsExactly(new BookingDraftRules.Hint("", "Im Beleg stehen noch 2 Termine ohne Eintrag: 16. Mai, 17. Mai"));
        assertThat(BookingDraftRules.hints(hotel, text + "Rückfahrt mit der Bahn: 20.05.2027, 08:12 ab Kiel", READ_ON)).filteredOn(h -> h.field().isEmpty())
                .containsExactly(new BookingDraftRules.Hint("", "Im Beleg steht noch ein Termin ohne Eintrag: 20. Mai"));
        assertThat(BookingDraftRules.hints(hotel, text + "Nacht zum 16.05.2027: 89,00 €\nGebucht am 03.01.2027 um 12:14 Uhr\nStornierbar bis 12.05.2027, 18:00 Uhr\n"
                + "10 % auf die nächste Reise, gültig bis 31.12.2027, 23:59 Uhr", READ_ON)).filteredOn(h -> h.field().isEmpty())
                .as("Preis je Nacht, Buchungstag, Frist und Werbung sind keine Termine der Reise").isEmpty();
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
