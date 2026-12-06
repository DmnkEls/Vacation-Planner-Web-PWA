package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Prüfregeln der Zuordnung (#114): nur Kennungen aus den Listen, Namen wörtlich aus dem Text. */
class BookingReaderTest {

    static final String HOTEL = """
            Booking.com – Ihre Buchung ist bestätigt
            Casa do Bairro
            Rua da Rosa 12, 1200-385 Lissabon
            Check-in: Sa, 20. Dezember 2026 (ab 15:00)
            Check-out: Sa, 27. Dezember 2026 (bis 11:00)
            Buchungsnummer: 4821.339.112
            Gesamtpreis € 912,00
            """;

    @Test
    void uebernimmtUnterkunftNurMitWoertlichemNamen() {
        BookingFacts facts = BookingFacts.of(HOTEL, BookingFactsTest.TODAY, c -> false);
        var json = JsonMapper.builder().build();
        var answer = json.readTree("""
                {"fluege":[],"unterkunft":{"name":"Casa do Bairro","adresse":"Rua da Rosa 12, 1200-385 Lissabon",
                 "checkin_datum":"D1","checkin_zeit":"T1","checkout_datum":"D2","checkout_zeit":"T2",
                 "telefon":"+351 999","email":"info@erfunden.pt"},"gesamtpreis":"A1","buchungsnummer":""}
                """);
        BookingDraft draft = BookingReader.accept(answer, HOTEL, facts);

        assertThat(draft.stay().name()).isEqualTo("Casa do Bairro");
        assertThat(draft.stay().address()).isEqualTo("Rua da Rosa 12, 1200-385 Lissabon");
        assertThat(draft.stay().checkInDate()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(draft.stay().checkInTime()).isEqualTo(LocalTime.of(15, 0));
        assertThat(draft.stay().phone()).isNull(); // steht nicht im Text
        assertThat(draft.stay().email()).isNull();
        assertThat(draft.totalAmount()).isEqualByComparingTo("912.00");

        var invented = json.readTree("""
                {"fluege":[],"unterkunft":{"name":"Hotel Erfunden","adresse":"","checkin_datum":"D1","checkin_zeit":"",
                 "checkout_datum":"D2","checkout_zeit":"","telefon":"","email":""},"gesamtpreis":"A9","buchungsnummer":""}
                """);
        BookingDraft none = BookingReader.accept(invented, HOTEL, facts);
        assertThat(none.stay()).isNull();
        assertThat(none.totalAmount()).isNull();
    }

    @Test
    void fluegeBrauchenGueltigeKennungen() {
        BookingFacts facts = BookingFacts.of(BookingFactsTest.FLIGHT_MAIL, BookingFactsTest.TODAY, BookingFactsTest.AIRPORTS::contains);
        var answer = JsonMapper.builder().build().readTree("""
                {"fluege":[
                  {"flug":"F1","von":"P1","nach":"P2","abflug_datum":"D1","abflug_zeit":"T1","ankunft_datum":"","ankunft_zeit":"T2"},
                  {"flug":"F2","von":"P2","nach":"P1","abflug_datum":"D2","abflug_zeit":"T3","ankunft_datum":"D2","ankunft_zeit":"T4"},
                  {"flug":"F9","von":"P1","nach":"P1","abflug_datum":"D1","abflug_zeit":"T1","ankunft_datum":"","ankunft_zeit":"T2"}],
                 "unterkunft":{"name":"","adresse":"","checkin_datum":"","checkin_zeit":"","checkout_datum":"","checkout_zeit":"","telefon":"","email":""},
                 "gesamtpreis":"A1","buchungsnummer":"R1"}
                """);
        BookingDraft draft = BookingReader.accept(answer, BookingFactsTest.FLIGHT_MAIL, facts);

        assertThat(draft.flights()).hasSize(2);
        assertThat(draft.flights().get(0).number()).isEqualTo("LH 1172");
        assertThat(draft.flights().get(1).from()).isEqualTo("LIS");
        assertThat(draft.reference()).isEqualTo("X7K9PQ");
        assertThat(draft.firstDay()).isEqualTo(LocalDate.of(2026, 12, 20));
    }

    @Test
    void ohneModellNurDerEindeutigeEinzelflug() {
        String mail = "Flug FR 1234\nFRA 06:10 – LIS 08:25\n20.12.2026\nBooking reference: ABC123";
        BookingFacts facts = BookingFacts.of(mail, BookingFactsTest.TODAY, BookingFactsTest.AIRPORTS::contains);
        BookingDraft draft = BookingReader.simpleFlight(facts).orElseThrow();
        assertThat(draft.flights().get(0).from()).isEqualTo("FRA");
        assertThat(draft.flights().get(0).departureTime()).isEqualTo(LocalTime.of(6, 10));

        BookingFacts two = BookingFacts.of(BookingFactsTest.FLIGHT_MAIL, BookingFactsTest.TODAY, BookingFactsTest.AIRPORTS::contains);
        assertThat(BookingReader.simpleFlight(two)).isEmpty();
    }
}
