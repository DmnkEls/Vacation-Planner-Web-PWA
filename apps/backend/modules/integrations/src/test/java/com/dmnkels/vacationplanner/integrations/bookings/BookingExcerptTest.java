package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Lange Belege: Zeilen mit Fakten bleiben, Kleingedrucktes und Wiederholungen fallen weg. */
class BookingExcerptTest {

    private static final String BOOKING = "Hotel Seeblick\nAnreise: 12.06.2027 ab 15:00 Uhr\nAbreise: 19.06.2027 bis 10:00 Uhr\nBuchungsnummer SB-20713";

    @Test
    void kurzerBelegBleibtGanz() {
        assertThat(BookingExcerpt.of(BOOKING)).isEqualTo(new BookingExcerpt.Excerpt(BOOKING, true));
    }

    @Test
    void wiederholteKopfzeilenNurEinmal() {
        String text = "Reisebüro Sonnenschein GmbH\n" + BOOKING + "\nReisebüro Sonnenschein GmbH\n\n  ";
        assertThat(BookingExcerpt.of(text).text()).isEqualTo("Reisebüro Sonnenschein GmbH\n" + BOOKING);
    }

    @Test
    void ausLangemTextBleibenDieFakten() {
        StringBuilder terms = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            terms.append("Absatz ").append(i).append(" der Bedingungen zur Haftung und zum Datenschutz im Reiseland\n");
        }
        BookingExcerpt.Excerpt excerpt = BookingExcerpt.of(terms + BOOKING + "\n" + terms.toString().replace("Absatz", "Punkt"));

        assertThat(excerpt.text()).contains(BOOKING.split("\n"));
        assertThat(excerpt.complete()).isTrue();
        assertThat(excerpt.text().lines().mapToDouble(BookingExcerpt::tokens).sum()).isLessThanOrEqualTo(BookingExcerpt.MAX_TOKENS);
    }

    @Test
    void sagtWennFaktenFehlen() {
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            many.append("Führung ").append(i).append(" am ").append(1 + i % 28).append(".06.2027 um 10:00 Uhr, Treffpunkt Tor ").append(i).append('\n');
        }
        assertThat(BookingExcerpt.of(many.toString()).complete()).isFalse();
    }

    @Test
    void langeZeileUmDasDatumHerum() {
        String line = "Bitte beachten Sie die Hinweise zu Ihrem Aufenthalt ".repeat(12) + "Anreise 12.06.2027 " + "und vieles mehr ".repeat(20);
        String text = line + "\n" + "Allgemeine Hinweise ohne Angaben\n".repeat(1) + "x\n".repeat(1200);
        assertThat(BookingExcerpt.of(text, 300).text()).contains("Anreise 12.06.2027").hasSizeLessThan(1200);
    }
}
