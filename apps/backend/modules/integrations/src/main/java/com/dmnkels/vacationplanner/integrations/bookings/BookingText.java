package com.dmnkels.vacationplanner.integrations.bookings;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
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
import java.util.concurrent.TimeUnit;

/**
 * Text aus einer geteilten Bestätigung (#114): Mail-Text, PDF mit Text über PDFBox, Scan oder Foto über Tesseract.
 * Tesseract arbeitet berechenbar – was es nicht lesen kann, fehlt, statt falsch dazustehen.
 */
@Component
public class BookingText {

    private static final Logger log = LoggerFactory.getLogger(BookingText.class);
    static final int MAX_PAGES = 4;
    static final int MIN_TEXT = 80;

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
                    part = ocr(content);
                    source = "SCAN";
                }
                case "html" -> part = Jsoup.parse(new String(content, StandardCharsets.UTF_8)).wholeText();
                default -> part = new String(content, StandardCharsets.UTF_8);
            }
            if (!text.isEmpty()) {
                text.append("\n\n");
            }
            text.append(part);
        }
        String clean = text.toString().replace(' ', ' ').replaceAll("[\\t\\x0B\\f\\r]+", " ")
                .replaceAll(" {2,}", " ").replaceAll("\\n{3,}", "\n\n").strip();
        if (clean.length() < 20) {
            throw new UnreadableException("Kein lesbarer Text gefunden.");
        }
        return new Extracted(clean.length() > 60_000 ? clean.substring(0, 60_000) : clean, source);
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
        if (type.contains("html") || name.endsWith(".html") || name.endsWith(".htm")) {
            return "html";
        }
        return "text";
    }

    /** Text der PDF; fast leer heißt Scan – dann Seiten rendern und lesen. */
    private String[] pdf(byte[] content) throws UnreadableException {
        try (PDDocument document = Loader.loadPDF(content)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(MAX_PAGES * 2);
            String text = stripper.getText(document);
            if (text.strip().length() >= MIN_TEXT) {
                return new String[]{text, "PDF"};
            }
            PDFRenderer renderer = new PDFRenderer(document);
            StringBuilder out = new StringBuilder();
            for (int page = 0; page < Math.min(MAX_PAGES, document.getNumberOfPages()); page++) {
                BufferedImage image = renderer.renderImageWithDPI(page, 300, ImageType.GRAY);
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(image, "png", png);
                out.append(ocr(png.toByteArray())).append('\n');
            }
            return new String[]{out.toString(), "SCAN"};
        } catch (IOException e) {
            throw new UnreadableException("Die PDF-Datei ließ sich nicht öffnen.");
        }
    }

    /** Tesseract über die Kommandozeile: Bild auf stdin, Text auf stdout, deutsch und englisch. */
    String ocr(byte[] image) throws UnreadableException {
        List<String> command = new ArrayList<>(List.of(tesseract, "stdin", "stdout", "-l", "deu+eng", "--psm", "3"));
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
