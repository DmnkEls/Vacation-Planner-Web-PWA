package com.dmnkels.vacationplanner.integrations.bookings;

import jakarta.mail.MessagingException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Text aus einer geteilten Bestätigung (#114): Mail-Text, gespeicherte Mail, PDF mit Text über PDFBox, Scan oder Foto
 * über Tesseract. Tesseract arbeitet berechenbar – was es nicht lesen kann, fehlt, statt falsch dazustehen.
 */
@Component
public class BookingText {

    private static final Logger log = LoggerFactory.getLogger(BookingText.class);
    static final int MAX_PAGES = 4;
    static final int MIN_TEXT = 80;
    private static final int MAX_ATTACHMENTS = 3;
    /** Datum, zwei Uhrzeiten und eine Nummer: So viel steht auf jeder Fahrkarte. */
    private static final int ENOUGH_FACTS = 4;

    /** {@code source}: TEXT, PDF oder SCAN. */
    public record Extracted(String text, String source) {
    }

    private final String tesseract;
    private final int timeoutSeconds;

    public BookingText(@Value("${app.bookings.tesseract:tesseract}") String tesseract,
                       @Value("${app.bookings.ocr-timeout-seconds:120}") int timeoutSeconds) {
        this.tesseract = tesseract;
        this.timeoutSeconds = timeoutSeconds;
    }

    public Extracted extract(String sharedText, String mediaType, String fileName, byte[] content) throws UnreadableException {
        StringBuilder text = new StringBuilder(sharedText == null ? "" : sharedText.strip());
        String source = "TEXT";
        if (content != null && content.length > 0) {
            String type = kind(mediaType, fileName);
            String part;
            switch (type) {
                case "pdf" -> {
                    String[] pdf = pdf(content);
                    part = pdf[0];
                    source = pdf[1];
                }
                case "image" -> {
                    part = withoutStatusBar(ocr(content));
                    source = "SCAN";
                }
                case "mail" -> part = mail(content);
                case "html" -> part = HtmlText.of(new String(content, StandardCharsets.UTF_8));
                default -> {
                    part = new String(content, StandardCharsets.UTF_8);
                    if (RAW_MAIL.matcher(part.substring(0, Math.min(part.length(), 20_000))).find()) {
                        part = mail(content);
                    }
                }
            }
            if (!text.isEmpty()) {
                text.append("\n\n");
            }
            text.append(part);
        }
        String clean = clean(text.toString());
        if (clean.length() < 20) {
            throw new UnreadableException("Kein lesbarer Text gefunden.");
        }
        return new Extracted(clean.length() > 60_000 ? clean.substring(0, 60_000) : clean, source);
    }

    /** Kopfzeilen einer gespeicherten Mail, die nur als „Text“ ankommt. */
    private static final Pattern RAW_MAIL = Pattern.compile("(?im)\\A(?:[\\w-]+:.*\\R(?:[ \\t].*\\R)*)*?mime-version:");

    /** Unsichtbare Zeichen (oft in Mails zwischen Beschriftung und Nummer) raus, Leerraum vereinheitlichen. */
    static String clean(String text) {
        return text.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\uFEFF\\u00AD\\u034F\\u061C]", "")
                .replaceAll("[\\t\\x0B\\f\\r\\u00A0\\u2007\\u2009\\u202F]+", " ")
                .replaceAll(" {2,}", " ").replaceAll(" ?\\n ?", "\n").replaceAll("\\n{3,}", "\n\n").strip();
    }

    static String kind(String mediaType, String fileName) {
        String type = mediaType == null ? "" : mediaType.toLowerCase(Locale.ROOT);
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (type.contains("pdf") || name.endsWith(".pdf")) {
            return "pdf";
        }
        if (type.startsWith("image/") || name.matches(".*\\.(png|jpe?g|webp|gif|bmp|tiff?)$")) {
            return "image";
        }
        if (type.contains("rfc822") || name.endsWith(".eml")) {
            return "mail";
        }
        if (type.contains("html") || name.endsWith(".html") || name.endsWith(".htm")) {
            return "html";
        }
        return "text";
    }

    /** Text der PDF; fast leer heißt Scan – dann Seiten rendern und lesen. */
    private String[] pdf(byte[] content) throws UnreadableException {
        try (PDDocument document = Loader.loadPDF(content)) {
            PDFTextStripper stripper = new PDFTextStripper();
            // Zeilen wie auf der Seite; sonst kommen Tabellenspalten in der Reihenfolge, in der die PDF sie speichert
            stripper.setSortByPosition(true);
            stripper.setEndPage(MAX_PAGES * 2);
            String text = joinedRanges(clean(stripper.getText(document)));
            if (text.length() >= MIN_TEXT) {
                return new String[]{text, "PDF"};
            }
            PDFRenderer renderer = new PDFRenderer(document);
            StringBuilder out = new StringBuilder();
            for (int page = 0; page < Math.min(MAX_PAGES, document.getNumberOfPages()); page++) {
                // 300 dpi auf A4 und A3; ein eingescanntes Plakat nicht größer als ein Handyfoto
                PDRectangle size = document.getPage(page).getCropBox();
                float dpi = Math.min(300, 72f * ScanImage.MAX_SIDE / Math.max(size.getWidth(), size.getHeight()));
                BufferedImage image = renderer.renderImageWithDPI(page, dpi, ImageType.GRAY);
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(image, "png", png);
                out.append(ocr(png.toByteArray())).append('\n');
            }
            return new String[]{out.toString(), "SCAN"};
        } catch (IOException e) {
            throw new UnreadableException("Die PDF-Datei ließ sich nicht öffnen.");
        }
    }

    private static final Pattern BROKEN_RANGE = Pattern.compile("(?m)^(\\d{1,2}\\.\\d{1,2}\\.(?:\\d{2,4})?) ?[-–] (?!\\d)(.*)\\R(\\d{1,2}\\.\\d{1,2}\\.(?:\\d{2,4})?)(?= )");

    /**
     * Ein Zeitraum, der in einer Tabellenspalte umbricht, steht nach Zeilen gelesen auseinander: „14.06.2027 – Hotel bestätigt“,
     * darunter „24.06.2027 Haus am Meer“. Zusammengesetzt: „14.06.2027 – 24.06.2027 Hotel bestätigt“, darunter „Haus am Meer“.
     */
    static String joinedRanges(String text) {
        return BROKEN_RANGE.matcher(text).replaceAll("$1 – $3 $2\n").replaceAll("\n ", "\n");
    }

    /** Mail-Inhalt, dahinter der Text der PDF-Anhänge. Ein unlesbarer Anhang verdirbt den Rest nicht. */
    private String mail(byte[] content) throws UnreadableException {
        MailText.Mail mail;
        try {
            mail = MailText.read(content);
        } catch (MessagingException | IOException e) {
            throw new UnreadableException("Die Mail ließ sich nicht öffnen.");
        }
        StringBuilder out = new StringBuilder(mail.text());
        for (byte[] pdf : mail.pdfs().subList(0, Math.min(MAX_ATTACHMENTS, mail.pdfs().size()))) {
            try {
                out.append("\n\n").append(pdf(pdf)[0]);
            } catch (UnreadableException e) {
                log.info("[bookings] Anhang übersprungen: {}", e.getMessage());
            }
        }
        return out.toString();
    }

    /**
     * Text eines Bildes. Kommen aus dem Bild, wie es ist, kaum Daten und Uhrzeiten heraus, folgt ein zweiter Versuch mit
     * dem geradegerückten und ausgeleuchteten; es zählt die Fassung mit mehr Fakten.
     */
    String ocr(byte[] image) throws UnreadableException {
        byte[] upright = ScanImage.upright(image);
        String first = ScanRows.of(tesseract(upright));
        if (MailText.facts(first) >= ENOUGH_FACTS) {
            return first;
        }
        Optional<byte[]> prepared = ScanImage.prepared(upright);
        if (prepared.isEmpty()) {
            return first;
        }
        String second = ScanRows.of(tesseract(prepared.get()));
        int gain = MailText.facts(second) - MailText.facts(first);
        return gain > 0 || gain == 0 && second.length() > first.length() ? second : first;
    }

    /** Uhrzeit, Empfang und Akkustand ganz oben auf einem Bildschirmfoto: „14:07 5G 87 %“, aber nicht „20:00 Uhr“ oder „10:00 12:30“. */
    private static final Pattern STATUS_BAR = Pattern.compile("(?iU)\\A\\s*\\W{0,3}\\d{1,2}:\\d{2}(?![.:\\d]|\\s*(?:uhr|h|[ap]\\.?m)\\b)"
            + "(?![^\\n]*(?:\\p{L}{4}|\\d:\\d))[^\\n]*\\n");

    /** Die Uhr des Handys ist nicht der Beginn der Tour. */
    static String withoutStatusBar(String text) {
        return STATUS_BAR.matcher(text).replaceFirst("");
    }

    /** Tesseract über die Kommandozeile: Bild auf stdin, Wörter mit ihrer Lage auf stdout, deutsch und englisch. */
    private String tesseract(byte[] image) throws UnreadableException {
        List<String> command = new ArrayList<>(List.of(tesseract, "stdin", "stdout", "-l", "deu+eng", "--psm", "3", "tsv"));
        try {
            Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (var in = process.getOutputStream()) {
                in.write(image);
            }
            byte[] out;
            try (InputStream stdout = process.getInputStream()) {
                out = stdout.readNBytes(2_000_000);
            }
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new UnreadableException("Die Texterkennung hat zu lange gebraucht.");
            }
            return new String(out, StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("[bookings] Tesseract nicht verfügbar: {}", e.getMessage());
            throw new UnreadableException("Die Texterkennung für Scans ist hier nicht eingerichtet.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UnreadableException("Die Texterkennung wurde unterbrochen.");
        }
    }

    /** Nichts Lesbares – die Nachricht geht so an den Nutzer. */
    public static class UnreadableException extends Exception {
        public UnreadableException(String message) {
            super(message);
        }
    }
}
