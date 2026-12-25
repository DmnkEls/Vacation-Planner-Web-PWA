package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Jeder gelesene Wert muss im Beleg stehen, sonst bleibt die Angabe leer. */
class BookingEvidenceTest {

    private static BookingEvidence in(String text) {
        return new BookingEvidence(text, BookingFacts.of(text, BookingFactsTest.TODAY, Set.of("FRA", "MRU", "BKK", "CGN", "ZAG", "LHR")::contains));
    }

    @Test
    void tagNurWennErImTextSteht() {
        BookingEvidence in = in("Anreise: 12. Juni 2027, Abreise: 19.06.2027");
        assertThat(in.day("2027-06-12")).isEqualTo(LocalDate.of(2027, 6, 12));
        assertThat(in.day("2026-06-12")).as("falsches Jahr berichtigt der Beleg").isEqualTo(LocalDate.of(2027, 6, 12));
        assertThat(in.day("2027-06-13")).isNull();
        assertThat(in.day("2027-13-40")).isNull();
        assertThat(in.day("bald")).isNull();
        assertThat(in.day(null)).isNull();
    }

    @Test
    void uhrzeitInJederSchreibweise() {
        assertThat(in("Check-in ab 15 Uhr").time("15:00")).isEqualTo(LocalTime.of(15, 0));
        assertThat(in("Departure 4:40 pm").time("16:40")).isEqualTo(LocalTime.of(16, 40));
        assertThat(in("Boarding 0735").time("07:35")).isEqualTo(LocalTime.of(7, 35));
        assertThat(in("Ankunft 13.06. 06:20").time("2027-06-13 06:20")).as("Datum davor stört nicht").isEqualTo(LocalTime.of(6, 20));
        assertThat(in("Ankunft 06:20").time("06:25")).isNull();
        assertThat(in("Ankunft 06:20").time(null)).isNull();
        assertThat(in("Betrag 16.40 €").time("16:40")).as("ein Preis ist keine Uhrzeit").isNull();
    }

    @Test
    void namenWoertlichOderDerBelegteAnfang() {
        BookingEvidence in = in("Haus am Meer\nStrandweg 5,\n18181 Graal-Müritz");
        assertThat(in.words("Haus am Meer", 120)).isEqualTo("Haus am Meer");
        assertThat(in.words("Strandweg 5, 18181 Graal-Müritz", 200)).isEqualTo("Strandweg 5, 18181 Graal-Müritz");
        assertThat(in.words("Strandweg 5, 18181 Graal–Müritz, Deutschland", 200)).isEqualTo("Strandweg 5, 18181 Graal–Müritz");
        assertThat(in.words("Hotel Erfunden", 120)).isNull();
        assertThat(in.words(null, 120)).isNull();
    }

    @Test
    void flughafenAusCodeKlammerOderName() {
        BookingEvidence codes = in("Frankfurt (FRA) – Bangkok/ Suv. Intl (BKK)");
        assertThat(codes.airport("FRA")).isEqualTo("FRA");
        assertThat(codes.airport("Bangkok/ Suv. Intl (BKK)")).isEqualTo("BKK");
        assertThat(codes.airport("MRU")).as("weder Code noch Ort im Text").isNull();

        BookingEvidence names = in("Hinflug Frankfurt – Mauritius");
        assertThat(names.airport("MRU")).as("der Ort steht da").isEqualTo("MRU");
        assertThat(names.airport("Frankfurt")).isEqualTo("FRA");
        assertThat(in("Köln-Bonn 07:10 – Zagreb (ZAG) 08:55").airport("Köln-Bonn")).isEqualTo("CGN");
        assertThat(in("Hinflug London – Frankfurt").airport("London")).as("mehrere Flughäfen").isNull();
        assertThat(in("Hinflug London (LHR)").airport("London")).isEqualTo("LHR");
    }

    @Test
    void nummernOhneAnhaengsel() {
        BookingEvidence in = in("Flug HB 2718 Y\nLinie K 41, Platz 12B\nICE 578 Wagen 9");
        assertThat(in.flightNumber("HB 2718 Y")).isEqualTo("HB 2718");
        assertThat(in.flightNumber("DE 9999")).isNull();
        assertThat(in.lineNumber("Linie K 41")).isEqualTo("K 41");
        assertThat(in.lineNumber("ICE 578")).isEqualTo("ICE 578");
        assertThat(in.lineNumber("ICE 999")).isNull();
        assertThat(in.busLine()).isEqualTo("K 41");
        assertThat(in("Linie 5 oder Linie 7").busLine()).as("zwei Linien").isNull();
    }

    @Test
    void buchungsnummerNurWennSieEineIst() {
        BookingEvidence in = in("Buchungsnummer: X7K9PQ\nFlug HB 4410 am 12.06.2027");
        assertThat(in.reference("X7K9PQ", List.of())).isEqualTo("X7K9PQ");
        assertThat(in.reference("Buchungsnummer: X7K9PQ", List.of())).isEqualTo("X7K9PQ");
        assertThat(in.reference("HB 4410", List.of("HB 4410"))).as("Flugnummer verwechselt").isEqualTo("X7K9PQ");
        assertThat(in.reference("12.06.2027", List.of())).isEqualTo("X7K9PQ");
        assertThat(in.reference(null, List.of())).isEqualTo("X7K9PQ");
        assertThat(in("Danke für Ihren Besuch").reference("DANKE", List.of())).isNull();
    }

    @Test
    void preisNurWennDerBetragDasteht() {
        assertThat(in("Tarif 80,00 €\nGesamtpreis 96,50 €").total(new BigDecimal("80")).amount()).as("beschriftet geht vor").isEqualByComparingTo("96.50");
        assertThat(in("Zimmer 80,00 €").total(new BigDecimal("80")).currency()).isEqualTo("EUR");
        assertThat(in("Zimmer 80,00 €").total(new BigDecimal("95"))).isNull();
        assertThat(in("Zimmer 80,00 €").total(null)).isNull();
    }

    @Test
    void zumTerminGehoertDerBeginn() {
        BookingEvidence in = in("Freitag, 02.07.2027, Einlass 17:00 Uhr, Beginn 18:30 Uhr");
        assertThat(in.start(LocalTime.of(17, 0))).isEqualTo(LocalTime.of(18, 30));
        assertThat(in.start(LocalTime.of(18, 30))).isEqualTo(LocalTime.of(18, 30));
        assertThat(in("Einlass 17:00 Uhr").start(LocalTime.of(17, 0))).isEqualTo(LocalTime.of(17, 0));
        assertThat(in("Doors open 7:00 pm").start(null)).isNull();
    }

    @Test
    void anUndAbreisezeitAusDemSatz() {
        BookingEvidence in = in("Die Zimmer stehen ab 14 Uhr bereit, am Abreisetag bitten wir, bis 10 Uhr auszuchecken.");
        assertThat(in.checkIn()).isEqualTo(LocalTime.of(14, 0));
        assertThat(in.checkOut()).isEqualTo(LocalTime.of(10, 0));
        assertThat(in("Check-in after 3 pm, check-out by 11am").checkIn()).isEqualTo(LocalTime.of(15, 0));
        assertThat(in("Zimmer ab 89 € pro Nacht").checkIn()).as("ein Preis").isNull();
        assertThat(in("Anreise ab 14 Uhr, sonntags Anreise ab 16 Uhr").checkIn()).as("nicht eindeutig").isNull();
    }
}
