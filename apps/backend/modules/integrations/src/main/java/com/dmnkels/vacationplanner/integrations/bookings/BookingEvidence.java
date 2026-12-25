package com.dmnkels.vacationplanner.integrations.bookings;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ein Wert gilt nur, wenn er im Beleg steht (#114): Das Sprachmodell liest Daten, Zeiten, Nummern und Namen, hier prüfen feste
 * Regeln jeden einzelnen am Text. Was sich nicht belegen lässt, wird {@code null} – lieber eine Lücke, die beim Prüfen
 * auffällt, als eine erfundene Angabe.
 */
final class BookingEvidence {

    private static final Pattern FLIGHT = Pattern.compile("(?<![A-Z0-9])([A-Z][A-Z0-9]|[0-9][A-Z])\\s?(\\d{1,4})(?!\\d)");
    private static final Pattern BUS_LINE = Pattern.compile("(?<!\\p{L})(?iu:linie|bus(?:linie)?|line|route)\\s+([A-Z]{0,3}\\s?\\d{1,5}[A-Z]?)(?![\\d:.,]\\d|\\p{L})");
    private static final Pattern LINE = Pattern.compile("(?iu)^(?:linie|line|bus|zug|train|nr\\.?)?\\s*(\\p{Lu}{0,4}\\s?\\d{1,5}\\p{Lu}?)$");
    /** Die Uhrzeit in der Antwort, auch wenn ein Datum davor oder „+1“ dahinter steht. */
    private static final Pattern CLOCK = Pattern.compile("(?<!\\d)(\\d{1,2}):(\\d{2})");
    private static final Pattern CODE = Pattern.compile("(?<![A-Za-z])([A-Z]{3})(?![A-Za-z])");

    private final String text;
    private final String squeezed;
    private final BookingFacts facts;

    BookingEvidence(String text, BookingFacts facts) {
        this.text = text;
        this.squeezed = squeeze(text);
        this.facts = facts;
    }

    /** Vergleichsform: klein, ohne Leerraum und Trennzeichen; Striche und Anführungszeichen vereinheitlicht. */
    static String squeeze(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\\s,;|·•]+", "").replaceAll("[\\u2010-\\u2015\\u2212]", "-")
                .replaceAll("[’‘`´]", "'").replaceAll("[“”„«»]", "\"");
    }

    boolean contains(String value) {
        String v = squeeze(value);
        return !v.isEmpty() && squeezed.contains(v);
    }

    /** Tag und Monat müssen im Text stehen. Ein falsch geratenes Jahr berichtigt der Beleg, wenn er nur einen solchen Tag nennt. */
    LocalDate day(String value) {
        if (value == null || value.length() < 10) {
            return null;
        }
        LocalDate read;
        try {
            read = LocalDate.parse(value.substring(0, 10));
        } catch (DateTimeException e) {
            return null;
        }
        List<LocalDate> same = facts.dates().stream().map(BookingFacts.Fact::value)
                .filter(d -> d.getMonth() == read.getMonth() && d.getDayOfMonth() == read.getDayOfMonth()).distinct().toList();
        return same.contains(read) ? read : same.size() == 1 ? same.getFirst() : null;
    }

    /** „16:40“ gilt, wenn der Text 16:40, 16.40 Uhr, 4:40 pm, 16h40 oder 1640 nennt. */
    LocalTime time(String value) {
        Matcher m = CLOCK.matcher(value == null ? "" : value);
        if (!m.find()) {
            return null;
        }
        int hour = Integer.parseInt(m.group(1)) % 24;
        int minute = Integer.parseInt(m.group(2));
        if (minute > 59) {
            return null;
        }
        LocalTime read = LocalTime.of(hour, minute);
        if (facts.times().stream().anyMatch(t -> t.value().equals(read))) {
            return read;
        }
        String digits = "(?<![\\d.,])(?:0?" + hour + "\\s?[:.h]\\s?" + m.group(2) + "|" + "%02d%s".formatted(hour, m.group(2)) + ")(?![\\d]|\\s?(?:€|EUR|kg))";
        return Pattern.compile(digits).matcher(text).find() ? read : null;
    }

    /** Ein Name, wie er im Text steht. Hat das Modell am Ende etwas ergänzt (etwa das Land), zählt der belegte Anfang. */
    String words(String value, int max) {
        String v = value == null ? "" : value.replaceAll("\\s+", " ").strip();
        while (v.length() >= 2) {
            if (v.length() <= max && contains(v)) {
                return v;
            }
            int cut = v.lastIndexOf(',');
            if (cut < 2) {
                return null;
            }
            v = v.substring(0, cut).strip();
        }
        return null;
    }

    /**
     * Der Flughafen-Code: Er steht im Text, oder im Text steht sein Ort („Frankfurt“ für FRA). Nennt das Modell nur den Ort,
     * folgt der Code aus der Klammer dahinter oder aus dem Ortsnamen; bei „London“ bleibt er offen.
     */
    String airport(String value) {
        if (value == null) {
            return null;
        }
        Matcher m = CODE.matcher(value);
        while (m.find()) {
            String code = m.group(1);
            if (facts.airports().stream().anyMatch(a -> a.value().equals(code)) || AirportNames.nameIn(text, code).isPresent()) {
                return code;
            }
        }
        if (!contains(value.replaceAll("\\(.*", ""))) {
            return null;
        }
        String place = value.replaceAll("\\(.*", "").strip();
        String named = AirportNames.code(value).orElse(null);
        if (named != null || place.length() < 3) {
            return named;
        }
        Matcher behind = Pattern.compile("(?iu:" + Pattern.quote(place) + ")[\\p{L} /.]{0,25}\\(([A-Z]{3})\\)").matcher(text);
        while (behind.find()) {
            String code = behind.group(1);
            if (facts.airports().stream().anyMatch(a -> a.value().equals(code))) {
                return code;
            }
        }
        return null;
    }

    /** „HB 2718 Y“ → „HB 2718“. */
    String flightNumber(String value) {
        Matcher m = FLIGHT.matcher(value == null ? "" : value.strip().toUpperCase(Locale.ROOT));
        if (!m.find()) {
            return null;
        }
        String number = m.group(1) + " " + m.group(2);
        return contains(number) ? number : null;
    }

    /** Die einzige Buslinie des Textes: „Linie K 41“, „Bus N480“. */
    String busLine() {
        List<String> lines = new ArrayList<>();
        Matcher m = BUS_LINE.matcher(text);
        while (m.find()) {
            if (!lines.contains(m.group(1))) {
                lines.add(m.group(1));
            }
        }
        return lines.size() == 1 ? lines.getFirst() : null;
    }

    /** Zug- oder Buslinie: „ICE 578“, „Linie K 41“ → „K 41“. */
    String lineNumber(String value) {
        String v = value == null ? "" : value.replaceAll("\\s+", " ").strip();
        if (!contains(v)) {
            return null;
        }
        String train = BookingFacts.trainNumber(v);
        if (train != null) {
            return train;
        }
        Matcher m = LINE.matcher(v);
        return m.find() ? m.group(1).strip() : null;
    }

    /** Die Buchungsnummer des Modells, wenn sie so im Text steht und wie eine aussieht; sonst die am besten beschriftete. */
    String reference(String value, List<String> others) {
        String read = value == null ? null : value.strip().replaceAll("^(?iu:\\p{L}+[-.:]*\\s*(?:nr\\.?|no\\.?)?\\s*[:#]\\s*)", "");
        // Groß- und Kleinschreibung zählt hier: „DANKE“ steht nicht im Text, nur weil er mit „Danke“ beginnt
        if (BookingFacts.isReference(read) && text.replaceAll("\\s+", "").contains(read.replaceAll("\\s+", "")) && others.stream().noneMatch(o -> squeeze(o).equals(squeeze(read)))) {
            return read;
        }
        return facts.references().stream().map(BookingFacts.Fact::value)
                .filter(r -> others.stream().noneMatch(o -> squeeze(o).equals(squeeze(r)))).findFirst().orElse(null);
    }

    /** Was der Text selbst als Gesamtpreis beschriftet, geht vor; sonst der gelesene Betrag, wenn es ihn im Text gibt. */
    BookingFacts.Amount total(java.math.BigDecimal read) {
        return facts.total().orElseGet(() -> read == null ? null : facts.amounts().stream().map(BookingFacts.Fact::value)
                .filter(a -> a.amount().compareTo(read) == 0).findFirst().orElse(null));
    }

    private static final Pattern DOORS = Pattern.compile("(?iu)(?:einlass|doors?(?: open)?|admission)[^\\d\\n]{0,12}$");
    private static final Pattern START = Pattern.compile("(?iu)(?<!\\p{L})(?:beginn|anfang|start(?:zeit|s)?|show(?:time)?|begins?)[^\\d\\n]{0,8}(\\d{1,2}[:.]\\d{2})");

    /** „Einlass 17:00 Uhr, Beginn 18:30 Uhr“: Der Termin ist der Beginn. */
    LocalTime start(LocalTime read) {
        if (read == null) {
            return null;
        }
        Matcher at = Pattern.compile("(?<!\\d)0?" + read.getHour() + "[:.]" + "%02d".formatted(read.getMinute())).matcher(text);
        Matcher start = START.matcher(text);
        if (!at.find() || !DOORS.matcher(text.substring(0, at.start())).find() || !start.find()) {
            return read;
        }
        LocalTime begins = time(start.group(1).replace('.', ':'));
        return begins == null ? read : begins;
    }

    private static final Pattern CHECK_IN = Pattern.compile("(?iu)(?:check-?\\s?in|anreise|zimmer|wohnung|apartment|bezug|beziehbar|rooms?)[^\\n]{0,60}?(?<!\\p{L})(?:ab|from|after)\\s+");
    private static final Pattern CHECK_OUT = Pattern.compile("(?iu)(?:check-?\\s?out|abreise|auszuchecken|r[äa]umen|verlassen)[^\\n]{0,60}?(?<!\\p{L})(?:bis|until|by|before)\\s+");

    /** „Die Zimmer stehen ab 14 Uhr bereit“ – die übliche Anreisezeit, die im Satz statt in der Tabelle steht. */
    LocalTime checkIn() {
        return after(CHECK_IN);
    }

    LocalTime checkOut() {
        return after(CHECK_OUT);
    }

    private static final Pattern ARRIVES = Pattern.compile("(?iu)check-?\\s?in|anreise|arriv|llegada|entrada|aankomst");

    /** Der Anreisetag aus der Zeile der Abreise: „Check-in 5 ottobre 2027, check-out 8 ottobre 2027“. */
    LocalDate arrivalBefore(LocalDate departure) {
        List<LocalDate> found = facts.dates().stream().filter(f -> f.value().isBefore(departure) && ARRIVES.matcher(f.context()).find()
                        && facts.dates().stream().anyMatch(o -> o.value().equals(departure) && o.context().equals(f.context())))
                .map(BookingFacts.Fact::value).distinct().toList();
        return found.size() == 1 ? found.getFirst() : null;
    }

    /** Die Uhrzeit direkt hinter dem Fund, wenn der Text nur eine solche nennt. */
    private LocalTime after(Pattern label) {
        List<LocalTime> found = new ArrayList<>();
        Matcher m = label.matcher(text);
        while (m.find()) {
            String behind = text.substring(m.end(), Math.min(text.length(), m.end() + 12));
            if (Character.isDigit(behind.isEmpty() ? ' ' : behind.charAt(0))) {
                // gefragt sind nur Uhrzeiten, für die das heutige Datum egal ist
                BookingFacts.of(behind, LocalDate.EPOCH, c -> false).times().stream().map(BookingFacts.Fact::value).findFirst()
                        .filter(t -> !found.contains(t)).ifPresent(found::add);
            }
        }
        return found.size() == 1 ? found.getFirst() : null;
    }

    /** Zeilen, in denen diese Uhrzeit steht – dort stehen meist auch Nummer und Orte. */
    List<String> linesWith(LocalTime time) {
        List<String> lines = new ArrayList<>();
        if (time != null) {
            for (String line : text.split("\\R")) {
                if (line.contains(time.toString()) || time.getHour() < 10 && line.contains(time.toString().substring(1))) {
                    lines.add(line);
                }
            }
        }
        return lines;
    }
}
