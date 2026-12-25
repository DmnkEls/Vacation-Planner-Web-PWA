package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Werbung geht gar nicht erst ans Sprachmodell; eine Buchung darf nie als Werbung gelten. */
class AdvertRulesTest {

    @Test
    void erkenntWerbung() {
        assertThat(advert("Sommer-Deals! Hamburg – Lissabon ab 49 €\nAbflug 12.06.2027, 07:10 Uhr\nJetzt buchen und sparen")).isTrue();
        assertThat(advert("Limited offer: Porto from Berlin, 3 July 2027\nBook now")).isTrue();
    }

    @Test
    void eineBuchungIstKeineWerbung() {
        assertThat(advert("Buchungsnummer: X7K9PQ\nFlug HB 4410 am 12.06.2027\nJetzt Sitzplatz sichern, Angebote ab 9 €")).isFalse();
        assertThat(advert("Ihre Buchung ist bestätigt\nHotel Seeblick, 12.06.2027\nNewsletter abmelden, Rabatt sichern")).isFalse();
        assertThat(advert("Hotel Seeblick\n12.06.2027 bis 14.06.2027\nJetzt buchen")).as("ein Werbewort allein reicht nicht").isFalse();
    }

    private static boolean advert(String text) {
        return AdvertRules.isAdvert(text, BookingFacts.of(text, BookingFactsTest.TODAY, c -> false));
    }
}
