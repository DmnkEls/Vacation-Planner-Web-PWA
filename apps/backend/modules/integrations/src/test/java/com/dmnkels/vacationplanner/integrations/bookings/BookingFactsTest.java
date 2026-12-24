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
        assertThat(f.amounts().get(0).id()).isEqualTo("A1");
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
        BookingFacts f = BookingFacts.of("Abflug 14:30 am 20.12.2026", TODAY, c -> false);
        assertThat(f.times()).extracting(BookingFacts.Fact::value).containsExactly(LocalTime.of(14, 30));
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
        assertThat(f.trains().get(0).id()).isEqualTo("Z1");
        assertThat(f.flights()).extracting(BookingFacts.Fact::value).containsExactly("FR 1234");
        assertThat(f.references()).extracting(BookingFacts.Fact::value).containsExactly("7Q4K9P");

        BookingFacts shinkansen = BookingFacts.of("Nozomi 21 Tokyo 09:00 → Kyoto 11:15, 15 Mar 2027, Car 7 Seat 12A", TODAY, c -> false);
        assertThat(shinkansen.trains()).extracting(BookingFacts.Fact::value).containsExactly("Nozomi 21");
    }
}
