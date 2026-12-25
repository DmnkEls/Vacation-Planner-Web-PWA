package com.dmnkels.vacationplanner.integrations.bookings;

import jakarta.mail.BodyPart;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Eine gespeicherte Mail (.eml) entschlüsselt: Betreff, Inhalt, Termine und PDF-Anhänge. Der Rohtext taugt nicht zum
 * Auswerten – Umlaute, Zeilen und oft der ganze Inhalt stecken darin verschlüsselt (quoted-printable, Base64).
 */
final class MailText {

    /** Anhänge, die nie eine Buchung enthalten, aber seitenlang sind. */
    private static final Pattern SMALL_PRINT = Pattern.compile("(?iu)(agb|bedingungen|terms|conditions|datenschutz|privacy|widerruf|formblatt|merkblatt|versicherung)");
    private static final int MAX_DEPTH = 8;
    private static final int MAX_BYTES = 15_000_000;

    /** @param pdfs PDF-Anhänge in der Reihenfolge der Mail, ohne Kleingedrucktes */
    record Mail(String text, List<byte[]> pdfs) {
    }

    private final List<String> plain = new ArrayList<>();
    private final List<String> html = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private final List<byte[]> pdfs = new ArrayList<>();

    private MailText() {
    }

    static Mail read(byte[] eml) throws MessagingException, IOException {
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(eml));
        MailText mail = new MailText();
        mail.collect(message, 0);
        StringBuilder text = new StringBuilder();
        String subject = message.getSubject();
        if (subject != null && !subject.isBlank()) {
            text.append("Betreff: ").append(subject.strip()).append("\n\n");
        }
        text.append(richer(String.join("\n\n", mail.plain), String.join("\n\n", mail.html)));
        mail.events.forEach(e -> text.append("\n\n").append(e));
        return new Mail(text.toString(), mail.pdfs);
    }

    private void collect(Part part, int depth) throws MessagingException, IOException {
        if (depth > MAX_DEPTH) {
            return;
        }
        if (part.isMimeType("multipart/*")) {
            Multipart parts = (Multipart) part.getContent();
            for (int i = 0; i < parts.getCount(); i++) {
                BodyPart p = parts.getBodyPart(i);
                collect(p, depth + 1);
            }
            return;
        }
        if (part.isMimeType("message/rfc822") && part.getContent() instanceof Part forwarded) {
            collect(forwarded, depth + 1);
            return;
        }
        String name = part.getFileName() == null ? "" : MimeUtility.decodeText(part.getFileName()).toLowerCase(Locale.ROOT);
        if (part.isMimeType("application/pdf") || name.endsWith(".pdf")) {
            if (!SMALL_PRINT.matcher(name).find()) {
                pdfs.add(bytes(part));
            }
        } else if (part.isMimeType("text/calendar") || name.endsWith(".ics")) {
            events.addAll(events(new String(bytes(part), StandardCharsets.UTF_8)));
        } else if (Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) {
            return;
        } else if (part.isMimeType("text/html")) {
            html.add(HtmlText.of(string(part)));
        } else if (part.isMimeType("text/plain")) {
            plain.add(string(part));
        }
    }

    /** Text im angegebenen Zeichensatz; ein unbekannter wird als UTF-8 gelesen. */
    private static String string(Part part) throws MessagingException, IOException {
        try {
            if (part.getContent() instanceof String s) {
                return s;
            }
        } catch (IOException e) {
            // unbekannter Zeichensatz
        }
        return new String(bytes(part), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(Part part) throws MessagingException, IOException {
        try (InputStream in = part.getInputStream()) {
            return in.readNBytes(MAX_BYTES);
        }
    }

    /**
     * Viele Mails bringen den Inhalt doppelt mit, als Text und als HTML – und oft steht im Text nur „Bitte im Browser
     * ansehen“. Es zählt die Fassung mit mehr Daten und Uhrzeiten; bei Gleichstand der aufgeräumtere Text.
     */
    static String richer(String plain, String html) {
        return html.isBlank() || !plain.isBlank() && facts(plain) >= facts(html) ? plain : html;
    }

    /** Wie viele Daten, Uhrzeiten und Buchungsnummern die Regeln finden – ein Maß dafür, wie brauchbar ein Text ist. */
    static int facts(String text) {
        BookingFacts f = BookingFacts.of(text, LocalDate.EPOCH, code -> false);
        return f.dates().size() + f.times().size() + f.references().size();
    }

    private static final Pattern EVENT = Pattern.compile("BEGIN:VEVENT(.*?)END:VEVENT", Pattern.DOTALL);
    private static final Pattern LOCAL_TIME = Pattern.compile("(\\d{4})(\\d{2})(\\d{2})(?:T(\\d{2})(\\d{2})\\d{2}(Z?))?");

    /** Termine aus einem Kalender-Anhang als lesbare Zeilen. Zeiten in UTC fallen weg: Die Ortszeit steht dort nicht. */
    static List<String> events(String ics) {
        List<String> out = new ArrayList<>();
        Matcher m = EVENT.matcher(ics.replaceAll("\\r?\\n[ \\t]", ""));
        while (m.find() && out.size() < 10) {
            String title = field(m.group(1), "SUMMARY");
            String start = when(field(m.group(1), "DTSTART"));
            if (title == null || start == null) {
                continue;
            }
            StringBuilder e = new StringBuilder("Termin: ").append(title).append("\nBeginn: ").append(start);
            String end = when(field(m.group(1), "DTEND"));
            if (end != null) {
                e.append("\nEnde: ").append(end);
            }
            String place = field(m.group(1), "LOCATION");
            if (place != null) {
                e.append("\nOrt: ").append(place);
            }
            out.add(e.toString());
        }
        return out;
    }

    private static String field(String event, String name) {
        Matcher m = Pattern.compile("(?m)^" + name + "(?:;[^:\\r\\n]*)?:(.+)$").matcher(event);
        return m.find() ? m.group(1).replace("\\n", " ").replace("\\,", ",").replace("\\;", ";").strip() : null;
    }

    private static String when(String value) {
        Matcher m = value == null ? null : LOCAL_TIME.matcher(value);
        if (m == null || !m.find()) {
            return null;
        }
        String day = m.group(3) + "." + m.group(2) + "." + m.group(1);
        return m.group(4) == null || "Z".equals(m.group(6)) ? day : day + ", " + m.group(4) + ":" + m.group(5) + " Uhr";
    }
}
