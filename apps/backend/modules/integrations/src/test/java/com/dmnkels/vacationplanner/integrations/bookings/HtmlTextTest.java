package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HtmlTextTest {

    @Test
    void beschriftungUndWertStehenInEinerZeile() {
        String text = HtmlText.of("""
                <html><head><style>td{color:red}</style></head><body>
                <h1>Ihre Buchung</h1>
                <table><tr><td>Check-in</td><td><b>04.06.2027</b></td><td>15:00</td></tr>
                <tr><td>Check-out</td><td><b>09.06.2027</b></td><td>11:00</td></tr></table>
                <p>Bis bald!</p></body></html>""");

        assertThat(text.lines()).containsExactly("Ihre Buchung", "Check-in 04.06.2027 15:00", "Check-out 09.06.2027 11:00", "Bis bald!");
    }

    @Test
    void tabellenFuersLayoutBleibenZeilenweise() {
        String text = HtmlText.of("""
                <table><tr><td><table><tr><td>Abflug</td><td>06:15</td></tr></table>
                <table><tr><td>Ankunft</td><td>08:40</td></tr></table></td></tr></table>""");

        assertThat(text.lines()).containsExactly("Abflug 06:15", "Ankunft 08:40");
    }

    @Test
    void verstecktesZaehltNicht() {
        String text = HtmlText.of("""
                <div style="display:none">Vorschautext 01.01.2020</div><script>var a = "02.02.2020";</script>
                <div>Zeile eins<br>Zeile zwei</div>""");

        assertThat(text.lines()).containsExactly("Zeile eins", "Zeile zwei");
    }
}
