package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class MailTextTest {

    private static byte[] eml(String... lines) {
        return String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8);
    }

    private static String base64(byte[] content) {
        return Base64.getMimeEncoder().encodeToString(content);
    }

    @Test
    void entschluesseltBetreffUmlauteUndZeilen() throws Exception {
        MailText.Mail mail = MailText.read(eml(
                "From: hotel@example.test",
                "Subject: =?UTF-8?Q?Best=C3=A4tigung_Ihrer_Buchung?=",
                "MIME-Version: 1.0",
                "Content-Type: text/plain; charset=UTF-8",
                "Content-Transfer-Encoding: quoted-printable",
                "",
                "Gr=C3=BCner Hof, Buchungsnummer: 4711-88",
                "Anreise: 04.06.2027 ab 15:00 Uhr, Abreise: =",
                "09.06.2027"));

        assertThat(mail.text()).startsWith("Betreff: Bestätigung Ihrer Buchung")
                .contains("Grüner Hof, Buchungsnummer: 4711-88")
                .contains("Anreise: 04.06.2027 ab 15:00 Uhr, Abreise: 09.06.2027");
        assertThat(mail.pdfs()).isEmpty();
    }

    @Test
    void nimmtDieFassungMitDenFakten() throws Exception {
        String html = "<table><tr><td>Hinflug</td><td>12.07.2027</td><td>06:15</td></tr></table>";
        MailText.Mail mail = MailText.read(eml(
                "MIME-Version: 1.0",
                "Content-Type: multipart/alternative; boundary=\"x\"",
                "",
                "--x",
                "Content-Type: text/plain; charset=UTF-8",
                "",
                "Bitte sehen Sie sich diese Mail im Browser an.",
                "--x",
                "Content-Type: text/html; charset=UTF-8",
                "Content-Transfer-Encoding: base64",
                "",
                base64(html.getBytes(StandardCharsets.UTF_8)),
                "--x--"));

        assertThat(mail.text()).contains("Hinflug 12.07.2027 06:15").doesNotContain("im Browser");
    }

    @Test
    void sammeltPdfAnhaengeOhneKleingedrucktes() throws Exception {
        byte[] ticket = BookingTextTest.pdf("Reiseplan");
        MailText.Mail mail = MailText.read(eml(
                "MIME-Version: 1.0",
                "Content-Type: multipart/mixed; boundary=\"x\"",
                "",
                "--x",
                "Content-Type: text/plain",
                "",
                "Ihre Unterlagen im Anhang.",
                "--x",
                "Content-Type: application/octet-stream; name=\"Reiseplan.pdf\"",
                "Content-Disposition: attachment; filename=\"Reiseplan.pdf\"",
                "Content-Transfer-Encoding: base64",
                "",
                base64(ticket),
                "--x",
                "Content-Type: application/pdf; name=\"AGB_2027.pdf\"",
                "Content-Disposition: attachment; filename=\"AGB_2027.pdf\"",
                "Content-Transfer-Encoding: base64",
                "",
                base64(BookingTextTest.pdf("Allgemeine Bedingungen")),
                "--x--"));

        assertThat(mail.pdfs()).hasSize(1);
        assertThat(mail.pdfs().getFirst()).isEqualTo(ticket);
    }

    @Test
    void liestWeitergeleiteteMail() throws Exception {
        MailText.Mail mail = MailText.read(eml(
                "MIME-Version: 1.0",
                "Content-Type: multipart/mixed; boundary=\"x\"",
                "",
                "--x",
                "Content-Type: text/plain",
                "",
                "Zur Info",
                "--x",
                "Content-Type: message/rfc822",
                "",
                "Subject: Ihre Fahrkarte",
                "MIME-Version: 1.0",
                "Content-Type: text/plain",
                "",
                "Hinfahrt am 03.05.2027 um 08:12 Uhr",
                "--x--"));

        assertThat(mail.text()).contains("Hinfahrt am 03.05.2027 um 08:12 Uhr");
    }

    @Test
    void machtAusTerminenLesbareZeilen() {
        String ics = String.join("\r\n", "BEGIN:VCALENDAR", "BEGIN:VEVENT", "SUMMARY:Stadtführung Altstadt",
                "DTSTART;TZID=Europe/Berlin:20270811T143000", "DTEND;TZID=Europe/Berlin:20270811T160000",
                "LOCATION:Marktplatz 1\\, Musterstadt", "END:VEVENT",
                "BEGIN:VEVENT", "SUMMARY:Flug", "DTSTART:20270812T043000Z", "END:VEVENT", "END:VCALENDAR");

        assertThat(MailText.events(ics)).containsExactly(
                "Termin: Stadtführung Altstadt\nBeginn: 11.08.2027, 14:30 Uhr\nEnde: 11.08.2027, 16:00 Uhr\nOrt: Marktplatz 1, Musterstadt",
                // UTC: welche Uhrzeit vor Ort gilt, steht im Termin nicht
                "Termin: Flug\nBeginn: 12.08.2027");
    }
}
