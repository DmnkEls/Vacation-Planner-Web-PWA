package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.bookings.BookingText.Extracted;
import com.dmnkels.vacationplanner.integrations.bookings.BookingText.UnreadableException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Text aus geteilten Bestätigungen (#114): Mail, HTML, PDF mit Text, Scan ohne Texterkennung. */
class BookingTextTest {

    /** Gibt es garantiert nicht: Scans laufen dann in die Meldung „nicht eingerichtet“. */
    static final BookingText NO_OCR = new BookingText("/nicht/vorhanden/tesseract", 5);

    static final String MAIL = "Ihre Buchungsbestätigung\nBuchungsnummer: X7K9PQ\nHinflug LH 1172 am 20.12.2026";

    @Test
    void erkenntDieArtAnTypUndDateiname() {
        assertThat(BookingText.kind("application/pdf", null)).isEqualTo("pdf");
        assertThat(BookingText.kind(null, "Ticket.PDF")).isEqualTo("pdf");
        assertThat(BookingText.kind("image/jpeg", "x")).isEqualTo("image");
        assertThat(BookingText.kind("", "scan.tiff")).isEqualTo("image");
        assertThat(BookingText.kind("text/html; charset=utf-8", null)).isEqualTo("html");
        assertThat(BookingText.kind(null, "mail.htm")).isEqualTo("html");
        assertThat(BookingText.kind("text/plain", "notiz.txt")).isEqualTo("text");
        assertThat(BookingText.kind(null, null)).isEqualTo("text");
    }

    @Test
    void geteilterTextWirdBereinigt() throws Exception {
        Extracted e = NO_OCR.extract("  Ihre\tBuchung   Nummer X7K9PQ\r\n\n\n\nHinflug am 20.12.  ", null, null, null);

        assertThat(e.source()).isEqualTo("TEXT");
        assertThat(e.text()).isEqualTo("Ihre Buchung Nummer X7K9PQ\n\nHinflug am 20.12.");
    }

    @Test
    void htmlWirdZuTextUndAnDenGeteiltenTextAngehaengt() throws Exception {
        byte[] html = "<html><body><p>Buchungsnummer: X7K9PQ</p><p>Hinflug LH 1172</p></body></html>"
                .getBytes(StandardCharsets.UTF_8);

        Extracted e = NO_OCR.extract("Weitergeleitet von Anna", "text/html", "mail.html", html);

        assertThat(e.source()).isEqualTo("TEXT");
        assertThat(e.text()).startsWith("Weitergeleitet von Anna\n\n")
                .contains("Buchungsnummer: X7K9PQ").contains("Hinflug LH 1172")
                .doesNotContain("<p>");
    }

    @Test
    void reinerTextAusDerDatei() throws Exception {
        Extracted e = NO_OCR.extract(null, "text/plain", "buchung.txt", MAIL.getBytes(StandardCharsets.UTF_8));

        assertThat(e.source()).isEqualTo("TEXT");
        assertThat(e.text()).isEqualTo(MAIL);
    }

    @Test
    void sehrLangerTextWirdGekuerzt() throws Exception {
        Extracted e = NO_OCR.extract("x".repeat(70_000), null, null, null);

        assertThat(e.text()).hasSize(60_000);
    }

    @Test
    void zuWenigTextIstNichtLesbar() {
        assertThatThrownBy(() -> NO_OCR.extract("  kurz  ", null, null, null))
                .isInstanceOf(UnreadableException.class)
                .hasMessage("Kein lesbarer Text gefunden.");
    }

    @Test
    void pdfMitTextWirdOhneTexterkennungGelesen() throws Exception {
        byte[] pdf = pdf("Buchungsbestätigung Nummer X7K9PQ", "Hinflug LH 1172 Frankfurt nach Lissabon am 20.12.2026",
                "Rückflug LH 1173 Lissabon nach Frankfurt am 27.12.2026");

        Extracted e = NO_OCR.extract(null, "application/pdf", "ticket.pdf", pdf);

        assertThat(e.source()).isEqualTo("PDF");
        assertThat(e.text()).contains("X7K9PQ").contains("LH 1172").contains("LH 1173");
    }

    @Test
    void pdfOhneTextBrauchtDieTexterkennung() throws Exception {
        byte[] scan = pdf();

        assertThatThrownBy(() -> NO_OCR.extract(null, "application/pdf", "scan.pdf", scan))
                .isInstanceOf(UnreadableException.class)
                .hasMessage("Die Texterkennung für Scans ist hier nicht eingerichtet.");
    }

    @Test
    void kaputtePdfLaesstSichNichtOeffnen() {
        byte[] kaputt = "kein PDF".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> NO_OCR.extract(null, "application/pdf", "ticket.pdf", kaputt))
                .isInstanceOf(UnreadableException.class)
                .hasMessage("Die PDF-Datei ließ sich nicht öffnen.");
    }

    @Test
    void fotoOhneTexterkennung() {
        assertThatThrownBy(() -> NO_OCR.extract(null, "image/png", "foto.png", new byte[]{1, 2, 3}))
                .isInstanceOf(UnreadableException.class)
                .hasMessage("Die Texterkennung für Scans ist hier nicht eingerichtet.");
    }

    @Test
    void fotoMitTexterkennung(@TempDir Path dir) throws Exception {
        // Ersatz für Tesseract: gibt das Bild von stdin unverändert als „Text“ auf stdout aus
        Path fake = dir.resolve("tesseract");
        Files.writeString(fake, "#!/bin/sh\ncat\n");
        Files.setPosixFilePermissions(fake, PosixFilePermissions.fromString("rwx------"));
        BookingText ocr = new BookingText(fake.toString(), 10);

        Extracted e = ocr.extract(null, "image/png", "foto.png", MAIL.getBytes(StandardCharsets.UTF_8));

        assertThat(e.source()).isEqualTo("SCAN");
        assertThat(e.text()).isEqualTo(MAIL);
    }

    /** PDF mit einer Seite; ohne Zeilen bleibt die Seite leer wie bei einem Scan. */
    static byte[] pdf(String... lines) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            if (lines.length > 0) {
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                    cs.setLeading(14);
                    cs.newLineAtOffset(50, 700);
                    for (String line : lines) {
                        cs.showText(line);
                        cs.newLine();
                    }
                    cs.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void uhrDerStatusleisteGehoertNichtZumBeleg() {
        assertThat(BookingText.withoutStatusBar("14:07 5G 87 %\nReykjavík: Walbeobachtung\n10:00 12:30")).isEqualTo("Reykjavík: Walbeobachtung\n10:00 12:30");
        assertThat(BookingText.withoutStatusBar("09:41\nDein Ticket")).isEqualTo("Dein Ticket");
        for (String keep : List.of("20:00 Uhr\nOper", "10:00 12:30\nPrag", "12.06.2027\nOper", "18:30 Konzert\nOper", "8:00 PM\nOper", "Dein Ticket\n09:41 5G\n")) {
            assertThat(BookingText.withoutStatusBar(keep)).isEqualTo(keep);
        }
    }

    @Test
    void zeitraumUeberZweiZeilenWirdZusammengesetzt() {
        assertThat(BookingText.joinedRanges("14.06.2027 – Hotel bestätigt\n24.06.2027 Haus am Meer\nEnde"))
                .isEqualTo("14.06.2027 – 24.06.2027 Hotel bestätigt\nHaus am Meer\nEnde");
        String whole = "14.06.2027 – 24.06.2027 Hotel\n25.06.2027 Ausflug";
        assertThat(BookingText.joinedRanges(whole)).isEqualTo(whole);
    }
}
