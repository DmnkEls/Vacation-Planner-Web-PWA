package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Regeln für harte Fakten (#114): nur gefundene Werte, Flughäfen nur aus dem Verzeichnis. */
class BookingFactsTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 6);
    static final Set<String> AIRPORTS = Set.of("FRA", "LIS", "MUC");

    static final String FLIGHT_MAIL = """
            Ihre Buchungsbestätigung
            Buchungsnummer: X7K9PQ
            Hinflug  LH 1172  Sa, 20.12.2026
            Frankfurt (FRA) 09:35 – Lissabon (LIS) 11:50
            Rückflug LH 1173  27. Dezember 2026
            Lissabon (LIS) 12:45 – Frankfurt (FRA) 16:55 Uhr
            Gesamtpreis: 389,98 EUR
            Steuern und Gebühren: 112,40 EUR
            """;

    @Test
    void findetDatenZeitenBetraegeCodesUndNummern() {
        BookingFacts f = BookingFacts.of(FLIGHT_MAIL, TODAY, AIRPORTS::contains);

        assertThat(f.dates()).extracting(BookingFacts.Fact::value)
                .containsExactly(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 27));
        assertThat(f.times()).extracting(BookingFacts.Fact::value)
                .containsExactly(LocalTime.of(9, 35), LocalTime.of(11, 50), LocalTime.of(12, 45), LocalTime.of(16, 55));
        assertThat(f.airports()).extracting(BookingFacts.Fact::value).containsExactly("FRA", "LIS");
        assertThat(f.flights()).extracting(BookingFacts.Fact::value).containsExactly("LH 1172", "LH 1173");
        assertThat(f.references()).extracting(BookingFacts.Fact::value).containsExactly("X7K9PQ");
        assertThat(f.amounts()).hasSize(2);
        assertThat(f.amounts().get(0).value().amount()).isEqualByComparingTo("389.98");
    }

    @Test
    void preiseSindKeineUhrzeitenUndDatenOhneJahrLiegenVorne() {
        BookingFacts f = BookingFacts.of("Zimmer 12.50 EUR pro Nacht\nCheck-in: 3. Januar ab 15:00\nCheck-out 05.01.", TODAY, c -> false);
        assertThat(f.times()).extracting(BookingFacts.Fact::value).containsExactly(LocalTime.of(15, 0));
        assertThat(f.dates()).extracting(BookingFacts.Fact::value)
                .containsExactly(LocalDate.of(2027, 1, 3), LocalDate.of(2027, 1, 5));
    }

    @Test
    void alleBetraegeEinerZeileUndDerGesamtpreis() {
        BookingFacts f = BookingFacts.of("Tarif 312,40 EUR, Steuern 86,20 EUR, Gesamtpreis 398,60 EUR", TODAY, c -> false);
        assertThat(f.amounts()).extracting(BookingFacts.Fact::context)
                .containsExactly("Tarif 312,40 EUR", "Steuern 86,20 EUR", "Gesamtpreis 398,60 EUR");
        assertThat(f.total().orElseThrow().amount()).isEqualByComparingTo("398.60");
        assertThat(total("Zwischensumme 80 €\nSumme Extras 20 €\nGesamtbetrag inkl. MwSt.:\n119,00 €")).isEqualTo("119.00 EUR");
        assertThat(total("Sous-total 20,00 €   Total payé : 28,00 €")).isEqualTo("28.00 EUR");
        assertThat(total("Total taxes: 12.00 USD\nTotal price: USD 240.00")).isEqualTo("240.00 USD");
        assertThat(total("Importe total: 55,00 €\nTotal: 55,00 €")).isEqualTo("55.00 EUR");
        assertThat(total("Gesamtpreis pro Person 399,00 €")).as("pro Person ist nicht der Gesamtpreis").isNull();
        assertThat(total("Reisepreis 399,00 € p. P.\nGesamt: 798,00 €")).isEqualTo("798.00 EUR");
        assertThat(total("Fahrpreis 24,90 € pro Person")).isNull();
        assertThat(total("Mietpreis 214,50 €, Kaution 800 €.")).isEqualTo("214.50 EUR");
        assertThat(total("Mietpreis 42,90 € / Tag, Kaution 800 €.")).isNull();
        assertThat(total("Gesamtpreis 100,00 €\nGesamtpreis 200,00 €")).as("zwei Buchungen").isNull();
        assertThat(total("Preis 49,90 €, Stornogebühr 10,00 €")).isNull();
        assertThat(total("Preis 120,00 €\nVor Ort zu zahlen: 14,00 €")).as("Kurtaxe").isNull();
        assertThat(BookingFacts.of("Zimmer 120,00 € pro Nacht", TODAY, c -> false).amounts().get(0).context()).isEqualTo("Zimmer 120,00 € pro Nacht");
    }

    private static String total(String text) {
        return BookingFacts.of(text, TODAY, c -> false).total().map(a -> a.amount().toPlainString() + " " + a.currency()).orElse(null);
    }

    @Test
    void bestaetigungenAusDemReiseland() {
        BookingFacts fr = BookingFacts.of("""
                Date : 25 mai 2027   Entrée : 14h30   Durée 2h30
                Commande n° ME-20931   2 adultes   Total payé : 28,00 €
                Commande passée le 1er février 2027 à 10h15. Commande confirmée.""", TODAY, c -> false);
        assertThat(fr.times()).extracting(BookingFacts.Fact::value).containsExactly(LocalTime.of(14, 30), LocalTime.of(10, 15));
        assertThat(fr.dates()).extracting(BookingFacts.Fact::value).containsExactly(LocalDate.of(2027, 5, 25), LocalDate.of(2027, 2, 1));
        assertThat(fr.references()).extracting(BookingFacts.Fact::value).containsExactly("ME-20931");

        BookingFacts es = BookingFacts.of("Fecha: 3 de junio de 2027 a las 18:00\nLocalizador: KXQWPT\nNúmero de reserva: 884412", TODAY, c -> false);
        assertThat(es.dates()).extracting(BookingFacts.Fact::value).containsExactly(LocalDate.of(2027, 6, 3));
        assertThat(es.references()).extracting(BookingFacts.Fact::value).containsExactly("KXQWPT", "884412");

        BookingFacts it = BookingFacts.of("12 agosto 2027, ore 9:30\nCodice di prenotazione: 7TR45X\nPrenotazione n. confermata", TODAY, c -> false);
        assertThat(it.dates()).extracting(BookingFacts.Fact::value).containsExactly(LocalDate.of(2027, 8, 12));
        assertThat(it.references()).extracting(BookingFacts.Fact::value).containsExactly("7TR45X");
    }

    @Test
    void volleStundenUndNummernMitPunkten() {
        BookingFacts f = BookingFacts.of("Check-in ab 15 Uhr, Check-out bis 10.30 Uhr\nBuchungsnummer: 4821.339.112.\nFlight time 2 h 15 m", TODAY, c -> false);
        assertThat(f.times()).extracting(BookingFacts.Fact::value).containsExactly(LocalTime.of(15, 0), LocalTime.of(10, 30));
        assertThat(f.references()).extracting(BookingFacts.Fact::value).containsExactly("4821.339.112");
    }

    @Test
    void deutschesAmIstKeinVormittag() {
        BookingFacts f = BookingFacts.of("Abflug 14:30 am 20.12.2026, Zimmer 3 am Pool", TODAY, c -> false);
        assertThat(f.times()).extracting(BookingFacts.Fact::value).containsExactly(LocalTime.of(14, 30));
        assertThat(BookingFacts.of("Check-in after 3 pm, check-out 10am, tour 7:30 p.m.", TODAY, c -> false).times()).extracting(BookingFacts.Fact::value)
                .containsExactly(LocalTime.of(15, 0), LocalTime.of(10, 0), LocalTime.of(19, 30));
    }

    static final String TRAIN_MAIL = """
            Ihre Fahrkarte – Deutsche Bahn
            Hinfahrt am 20.12.2026
            München Hbf ab 08:28 Gleis 18  ICE 578
            Köln Hbf an 13:05
            Rückfahrt 27.12.2026
            Köln Hbf ab 14:54 ICE 615 Wagen 9, Sitzplatz 45
            München Hbf an 19:31
            Auftragsnummer: 7Q4K9P
            Gesamtpreis 119,80 €
            """;

    @Test
    void findetZugnummernNurInBahnzeilenUndNichtAlsFlug() {
        BookingFacts f = BookingFacts.of(TRAIN_MAIL + "Flug FR 1234 nach MUC\n", TODAY, AIRPORTS::contains);
        assertThat(f.trains()).extracting(BookingFacts.Fact::value).containsExactly("ICE 578", "ICE 615");
        assertThat(f.flights()).extracting(BookingFacts.Fact::value).containsExactly("FR 1234");
        assertThat(f.references()).extracting(BookingFacts.Fact::value).containsExactly("7Q4K9P");

        BookingFacts shinkansen = BookingFacts.of("Nozomi 21 Tokyo 09:00 → Kyoto 11:15, 15 Mar 2027, Car 7 Seat 12A", TODAY, c -> false);
        assertThat(shinkansen.trains()).extracting(BookingFacts.Fact::value).containsExactly("Nozomi 21");
        assertThat(BookingFacts.of("NJ 40491 Wien Hbf - Hamburg Hbf", TODAY, c -> false).trains()).extracting(BookingFacts.Fact::value).containsExactly("NJ 40491");
    }

    /** Beschriftungen, an denen frühere Belege scheiterten – die verlässlichste zuerst. */
    @Test
    void buchungsnummernNachBeschriftung() {
        assertThat(references("Dein Buchungscode für den Check-in: QK7RTZ")).containsExactly("QK7RTZ");
        assertThat(references("Reservierung RG558201")).containsExactly("RG558201");
        assertThat(references("Buchungs-/Rechnungsnummer: 8841207/1")).containsExactly("8841207/1");
        assertThat(references("Buchungsbestätigung Nr. 2027-0391")).containsExactly("2027-0391");
        assertThat(references("Buchung NT 90317 vom 02.01.2027")).containsExactly("NT 90317");
        assertThat(references("Fahrschein FK-31882")).containsExactly("FK-31882");
        assertThat(references("Rechnungsnummer 4711-08\nAuftrag R4T9WZ\nBuchungsnummer 77410526")).containsExactly("77410526", "R4T9WZ", "4711-08");
        assertThat(references("BUCHUNG DATUM ABFLUG\nReservierung am 12.06.2027\nBestellung 2027")).isEmpty();
    }

    private static java.util.List<String> references(String text) {
        return BookingFacts.of(text, TODAY, c -> false).references().stream().map(BookingFacts.Fact::value).toList();
    }

    @Test
    void weitereDatumsformate() {
        assertThat(dates("15JUN27 und 03-07-2027 und 2027/08/01")).containsExactly(LocalDate.of(2027, 6, 15), LocalDate.of(2027, 7, 3), LocalDate.of(2027, 8, 1));
        assertThat(dates("Check-in 06/15/2027, Check-out 07/02/2027")).as("Monat zuerst, sobald eine Zahl über 12 an zweiter Stelle steht")
                .containsExactly(LocalDate.of(2027, 6, 15), LocalDate.of(2027, 7, 2));
        assertThat(dates("Check-in 05/07/2027")).containsExactly(LocalDate.of(2027, 7, 5));
        assertThat(dates("Saturday, 3 July")).as("ohne Jahr: das nächste, in dem der Wochentag stimmt").containsExactly(LocalDate.of(2027, 7, 3));
        assertThat(dates("Montag, 3. Juli")).containsExactly(LocalDate.of(2028, 7, 3));
        assertThat(dates("3. Juli")).containsExactly(LocalDate.of(2027, 7, 3));
    }

    private static java.util.List<LocalDate> dates(String text) {
        return BookingFacts.of(text, TODAY, c -> false).dates().stream().map(BookingFacts.Fact::value).toList();
    }

    @Test
    void falscherWochentagFaelltAuf() {
        assertThat(BookingFacts.of("Anreise: Mo., 12.06.2027\nAbreise: Sa., 19.06.2027", TODAY, c -> false).oddWeekdays())
                .containsExactly(LocalDate.of(2027, 6, 12));
    }

    @Test
    void flugzeitVonBisIstKeineDauer() {
        BookingFacts f = BookingFacts.of("Voraussichtliche Flugzeit: 12:45 – 14:20 Uhr (1h 35m)\nFlugzeit: 2h 15", TODAY, c -> false);
        assertThat(f.times()).extracting(BookingFacts.Fact::value).containsExactly(LocalTime.of(12, 45), LocalTime.of(14, 20));
    }
}
