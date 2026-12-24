package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.menus.MenuPrices;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Harte Fakten einer Bestätigung (#114), nur mit Regeln gefunden: Daten, Uhrzeiten, Beträge, Flughafen-Codes,
 * Flugnummern, Zugnummern, Buchungsnummern. Jeder Fund bekommt eine Kennung (D1, T1, A1, P1, F1, Z1, R1); das Sprachmodell darf
 * nur auf diese Kennungen zeigen, nie eigene Werte nennen.
 */
public final class BookingFacts {

    static final int MAX_EACH = 30;

    public record Fact<T>(String id, T value, String context) {
    }

    public record Amount(BigDecimal amount, String currency) {
    }

    private static final Map<String, Integer> MONTHS = new LinkedHashMap<>();

    static {
        String[][] names = {
                {"januar", "jänner", "january", "jan"}, {"februar", "feber", "february", "feb"}, {"märz", "maerz", "march", "mär", "mar", "mrz"},
                {"april", "apr"}, {"mai", "may"}, {"juni", "june", "jun"}, {"juli", "july", "jul"},
                {"august", "aug"}, {"september", "sept", "sep"}, {"oktober", "october", "okt", "oct"},
                {"november", "nov"}, {"dezember", "december", "dez", "dec"},
                // Bestätigungen aus dem Reiseland: französisch, spanisch, italienisch, portugiesisch
                {"janvier", "enero", "gennaio", "janeiro"}, {"février", "fevrier", "febrero", "febbraio", "fevereiro"},
                {"mars", "marzo", "março"}, {"avril", "abril", "aprile"}, {"mayo", "maggio", "maio"},
                {"juin", "junio", "giugno", "junho"}, {"juillet", "julio", "luglio", "julho"}, {"août", "aout", "agosto"},
                {"septembre", "septiembre", "settembre", "setembro"}, {"octobre", "octubre", "ottobre", "outubro"},
                {"novembre", "noviembre", "novembro"}, {"décembre", "decembre", "diciembre", "dicembre", "dezembro"}};
        for (int m = 0; m < names.length; m++) {
            for (String n : names[m]) {
                MONTHS.put(n, m % 12 + 1);
            }
        }
    }

    private static final String MONTH = "(" + String.join("|", MONTHS.keySet().stream()
            .sorted((a, b) -> b.length() - a.length()).toList()) + ")\\.?";
    private static final Pattern NUMERIC_DATE = Pattern.compile("(?<!\\d)(\\d{1,2})[./](\\d{1,2})[./](\\d{4}|\\d{2})(?!\\d)");
    private static final Pattern ISO_DATE = Pattern.compile("(?<!\\d)(\\d{4})-(\\d{2})-(\\d{2})(?!\\d)");
    private static final Pattern DAY_MONTH = Pattern.compile("(?iu)(?<!\\d)(\\d{1,2})(?:\\.|er|º|°)?\\s+(?:de\\s+)?" + MONTH + "(?:\\s+(?:del?\\s+)?(\\d{4}))?(?![\\p{L}])");
    private static final Pattern MONTH_DAY = Pattern.compile("(?iu)(?<![\\p{L}])" + MONTH + "\\s+(\\d{1,2})(?:st|nd|rd|th)?,?(?:\\s+(\\d{4}))?(?!\\d)");
    /** 14:30, 2:30 pm oder 14.30 Uhr – ein Punkt nur mit „Uhr“, sonst wäre jeder Preis wie 12.50 eine Uhrzeit. */
    private static final Pattern TIME = Pattern.compile("(?i)(?<![\\d:.,])([01]?\\d|2[0-3])(?::([0-5]\\d)(?:\\s*(am|pm|a\\.m\\.|p\\.m\\.))?|\\.([0-5]\\d)\\s*Uhr|\\s?h\\s?([0-5]\\d)(?!\\s?m)|\\s*Uhr)(?![\\d:])");
    /** Davor steht eine Dauer, keine Uhrzeit: „Durée 2h30“, „Flugdauer: 2 h 15“. */
    private static final Pattern DURATION = Pattern.compile("(?iu)(dauer|dur[ée]e|duraci[óo]n|durata|dura[çc][ãa]o|duration|fahrzeit|flugzeit)[^\\d\\n]{0,15}$");
    private static final Pattern SHORT_DATE = Pattern.compile("(?<![\\d.])(\\d{1,2})\\.(\\d{1,2})\\.(?!\\d)");
    private static final Pattern IATA = Pattern.compile("(?<![A-Za-z])([A-Z]{3})(?![A-Za-z])");
    private static final Pattern FLIGHT = Pattern.compile("(?<![A-Za-z0-9])([A-Z][A-Z0-9]|[0-9][A-Z])\\s?(\\d{1,4})(?![0-9])");
    /** Zuggattung und Nummer: ICE 578, RJX 63, TGV 9576, Frecciarossa-Kürzel FR 9541, Shinkansen „Nozomi 21“. */
    private static final Pattern TRAIN = Pattern.compile("(?<![\\p{L}\\d])(ICE|ECE|EC|IC|IRE|IR|RE|RB|EN|NJ|RJX|RJ|TGV|OUIGO|EST|FR|FA|FB|AVE|ALVIA|AVLO|TER|SJ|"
            + "Nozomi|Hikari|Kodama|Hayabusa|Hayate|Yamabiko|Nasuno|Komachi|Tsubasa|Toki|Tanigawa|Kagayaki|Hakutaka|Tsurugi|Asama|"
            + "Sakura|Mizuho|Tsubame|Kamome|Haruka|Narita Express|N'EX)\\s?(\\d{1,5})(?!\\d)");
    private static final Pattern RAIL_LINE = Pattern.compile("(?i).*(zug|bahn|gleis|wagen|sitzplatz|platz|abfahrt|ankunft|train|"
            + "coach|car |seat|platform|departure|arrival|shinkansen|reserv|fahrt|ticket|号).*");
    /** Booking.com schreibt Punkte in die Nummer („4821.339.112“); ein Punkt am Satzende gehört nicht dazu. */
    private static final String CODE = "([A-Z0-9](?:[A-Z0-9-]|\\.(?=\\d)){4,24})";
    private static final Pattern REFERENCE = Pattern.compile("(?i)(?:buchungs(?:nummer|code|referenz)|best[äa]tigungs(?:nummer|code)|"
            + "reservierungs(?:nummer|code)|booking (?:reference|number|code|id)|confirmation (?:number|code)|"
            + "reservation (?:number|code)|pnr|record locator|auftragsnummer)\\s*(?:nr\\.?|no\\.?|#)?\\s*[:#.]?\\s*" + CODE);
    /** Allgemeine Wörter wie „Commande“ oder „Order“ zählen nur mit „Nummer“ dahinter oder davor. */
    private static final Pattern REFERENCE_NUMBERED = Pattern.compile("(?iu)(?:(?<!\\p{L})(?:commande|r[ée]servation|dossier|reserva|pedido|"
            + "prenotazione|ordine|encomenda|order|itinerary|bestell(?:ung|ungs)?|vorgangs|buchungs|auftrags|ticket)[\\s-]*"
            + "(?:n\\s?[°º]|n\\.\\s?[°º]|nr\\.?|no\\.?|number|num[ée]ro|n[úu]mero|nummer|id|#)|"
            + "(?:num[ée]ro|n[úu]mero|numero|c[óo]digo|codice|r[ée]f[ée]rence|referencia|n[°º])\\s+(?:d[ei]\\s+)?(?:la\\s+)?"
            + "(?:commande|r[ée]servation|dossier|reserva|pedido|prenotazione|ordine|encomenda)|(?<!\\p{L})localizador)"
            + "\\s*[:#.]?\\s*" + CODE);
    /** Beschriftung direkt vor dem Betrag, der insgesamt zu zahlen ist – nicht „Zwischensumme“ oder „Sous-total“. */
    private static final Pattern TOTAL = Pattern.compile("(?iu)(?<![\\p{L}-])(?<!sub\\s)(?:gesamt(?:preis|betrag|summe|kosten)?|endbetrag|endpreis|"
            + "rechnungsbetrag|reisepreis|(?:prix|montant|precio|importe|prezzo|importo|preço|valor|grand|amount)\\s+total[e]?|"
            + "total[e]?(?:\\s+(?:price|amount|cost|paid|due|pay[ée]e?|pagado|pagato|pago|ttc|general|général))?)"
            + "(?!\\s*(?:d[eio]s?\\s+)?(?:steuer|tax|geb[üu]hr|fees|impuesto|tasse))"
            + "(?:(?!(?<!\\p{L})(?:pro|per|par|por|je)(?!\\p{L}))[^\\d\\n,;]){0,30}$");
    /** Drei Großbuchstaben, die in Bestätigungen oft vorkommen, aber keine Flughäfen meinen. */
    private static final Set<String> NOT_AIRPORTS = Set.of("EUR", "USD", "GBP", "CHF", "JPY", "SEK", "NOK", "DKK", "PLN",
            "CZK", "HUF", "TRY", "AED", "THB", "PDF", "THE", "AND", "FOR", "VAT", "TAX", "PNR", "UTC", "GMT", "CET", "CEST",
            "MEZ", "MESZ", "ESTA", "IBAN", "BIC", "NEW", "TEL", "FAX", "WWW", "COM", "APP", "UHR", "NUR", "PER", "MIT",
            "VON", "BIS", "DER", "DIE", "DAS", "UND", "ODER", "ADT", "CHD", "INF", "OK", "ID", "NR", "SIE", "IHR", "FLUG",
            "ICE", "TGV", "RJX", "IRE", "AVE", "EST", "ZUG", "BUS", "DB", "SBB", "OBB", "JR");

    private final List<Fact<LocalDate>> dates;
    private final List<Fact<LocalTime>> times;
    private final List<Fact<Amount>> amounts;
    private final Amount total;
    private final List<Fact<String>> airports;
    private final List<Fact<String>> flights;
    private final List<Fact<String>> trains;
    private final List<Fact<String>> references;

    private BookingFacts(List<Fact<LocalDate>> dates, List<Fact<LocalTime>> times, List<Fact<Amount>> amounts, Amount total,
                         List<Fact<String>> airports, List<Fact<String>> flights, List<Fact<String>> trains,
                         List<Fact<String>> references) {
        this.dates = dates;
        this.times = times;
        this.amounts = amounts;
        this.total = total;
        this.airports = airports;
        this.flights = flights;
        this.trains = trains;
        this.references = references;
    }

    /**
     * @param today       für Daten ohne Jahr: das nächste solche Datum ab heute
     * @param isAirport   prüft Codes gegen das Flughafen-Verzeichnis
     */
    public static BookingFacts of(String text, LocalDate today, Predicate<String> isAirport) {
        List<Fact<LocalDate>> dates = new ArrayList<>();
        List<int[]> dateSpans = new ArrayList<>();
        collectDates(text, today, dates, dateSpans);

        List<Fact<LocalTime>> times = new ArrayList<>();
        Matcher t = TIME.matcher(text);
        while (t.find() && times.size() < MAX_EACH) {
            if (inside(dateSpans, t.start()) || DURATION.matcher(text.substring(Math.max(0, t.start() - 40), t.start())).find()) {
                continue;
            }
            int hour = Integer.parseInt(t.group(1));
            String minutes = t.group(2) != null ? t.group(2) : t.group(4) != null ? t.group(4) : t.group(5) != null ? t.group(5) : "0";
            String half = t.group(3) == null ? "" : t.group(3).toLowerCase(Locale.ROOT).replace(".", "");
            if (hour > 12) {
                half = ""; // „14:30 am 20.12.“ – deutsches „am“, kein Vormittag
            }
            if (half.equals("pm") && hour < 12) {
                hour += 12;
            } else if (half.equals("am") && hour == 12) {
                hour = 0;
            }
            LocalTime time = LocalTime.of(hour, Integer.parseInt(minutes));
            if (times.stream().noneMatch(f -> f.value().equals(time) && f.context().equals(context(text, t.start())))) {
                times.add(new Fact<>("T" + (times.size() + 1), time, context(text, t.start())));
            }
        }

        List<Fact<Amount>> amounts = new ArrayList<>();
        Amount total = collectAmounts(text, amounts);

        List<Fact<String>> airports = new ArrayList<>();
        Matcher a = IATA.matcher(text);
        while (a.find() && airports.size() < MAX_EACH) {
            String code = a.group(1);
            if (!NOT_AIRPORTS.contains(code) && airports.stream().noneMatch(f -> f.value().equals(code)) && isAirport.test(code)) {
                airports.add(new Fact<>("P" + (airports.size() + 1), code, context(text, a.start())));
            }
        }

        List<Fact<String>> flights = new ArrayList<>();
        Matcher f = FLIGHT.matcher(text);
        while (f.find() && flights.size() < MAX_EACH) {
            String number = f.group(1) + " " + f.group(2);
            String line = context(text, f.start());
            // nur in Zeilen, die nach Flug aussehen – sonst sind „A1“ oder „B2“ meist etwas anderes
            if (!line.toLowerCase(Locale.ROOT).matches(".*(flug|flight|abflug|departure|ankunft|arrival|operated|durchgeführt).*")
                    && airports.stream().noneMatch(p -> line.contains(p.value()))) {
                continue;
            }
            if (flights.stream().noneMatch(x -> x.value().equals(number))) {
                flights.add(new Fact<>("F" + (flights.size() + 1), number, line));
            }
        }

        List<Fact<String>> trains = new ArrayList<>();
        Matcher z = TRAIN.matcher(text);
        while (z.find() && trains.size() < MAX_EACH) {
            String number = z.group(1) + " " + z.group(2);
            String line = context(text, z.start());
            // eine Flugnummer wie „FR 1234“ ist kein Frecciarossa; Zugnummern nur in Zeilen, die nach Bahn aussehen
            if (flights.stream().anyMatch(x -> x.value().equals(number)) || !RAIL_LINE.matcher(line).matches()) {
                continue;
            }
            if (trains.stream().noneMatch(x -> x.value().equals(number))) {
                trains.add(new Fact<>("Z" + (trains.size() + 1), number, line));
            }
        }

        List<Fact<String>> references = new ArrayList<>();
        collectReferences(text, REFERENCE.matcher(text), "(?i).*\\d.*|[A-Z]{5,8}", references);
        collectReferences(text, REFERENCE_NUMBERED.matcher(text), ".*\\d.*|[A-Z]{6}", references);
        return new BookingFacts(dates, times, amounts, total, airports, flights, trains, references);
    }

    private static void collectReferences(String text, Matcher r, String valid, List<Fact<String>> references) {
        while (r.find() && references.size() < 5) {
            String ref = r.group(1).toUpperCase(Locale.ROOT);
            if (r.group(1).matches(valid) && references.stream().noneMatch(x -> x.value().equals(ref))) {
                references.add(new Fact<>("R" + (references.size() + 1), ref, context(text, r.start())));
            }
        }
    }

    /**
     * Alle Beträge, auch mehrere je Zeile, jeder mit dem Text davor: „Tarif 312,40 EUR“, „Gesamtpreis 398,60 EUR“. Steht
     * nur der Betrag in der Zeile, zählt die Zeile davor als Beschriftung.
     *
     * @return der als Gesamtpreis beschriftete Betrag; {@code null}, wenn es keinen oder verschiedene gibt
     */
    private static Amount collectAmounts(String text, List<Fact<Amount>> amounts) {
        List<Amount> totals = new ArrayList<>();
        String previous = "";
        for (String raw : text.split("\\R")) {
            String line = raw.replaceAll("\\s+", " ").trim();
            if (line.isEmpty()) {
                continue;
            }
            int from = 0;
            List<MenuPrices.Price> prices = MenuPrices.all(line);
            for (MenuPrices.Price price : prices) {
                String label = line.substring(from, price.start()).replaceAll("^[\\s,;|·–-]+", "");
                if (from == 0 && label.codePoints().noneMatch(Character::isLetter)) {
                    label = previous + " " + label;
                }
                Amount amount = new Amount(price.amount(), price.currency());
                if (TOTAL.matcher(label).find() && totals.stream().noneMatch(t -> same(t, amount))) {
                    totals.add(amount);
                }
                // bei nur einem Betrag mit dem Rest der Zeile: „120,00 € pro Nacht“
                String context = clip(label + line.substring(price.start(), prices.size() == 1 ? line.length() : price.end()));
                if (amounts.size() < MAX_EACH && amounts.stream().noneMatch(a -> a.context().equals(context))) {
                    amounts.add(new Fact<>("A" + (amounts.size() + 1), amount, context));
                }
                from = price.end();
            }
            previous = line;
        }
        return totals.size() == 1 ? totals.get(0) : null;
    }

    private static boolean same(Amount a, Amount b) {
        return a.currency().equals(b.currency()) && a.amount().compareTo(b.amount()) == 0;
    }

    private static void collectDates(String text, LocalDate today, List<Fact<LocalDate>> dates, List<int[]> spans) {
        record Hit(int start, int end, LocalDate date) {
        }
        List<Hit> hits = new ArrayList<>();
        Matcher m = NUMERIC_DATE.matcher(text);
        while (m.find()) {
            int year = Integer.parseInt(m.group(3));
            add(hits, m, year < 100 ? 2000 + year : year, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)), (s, e, d) -> new Hit(s, e, d));
        }
        m = SHORT_DATE.matcher(text);
        while (m.find()) {
            int month = Integer.parseInt(m.group(2));
            int day = Integer.parseInt(m.group(1));
            if (month >= 1 && month <= 12) {
                add(hits, m, nextYear(today, month, day), month, day, (s, e, d) -> new Hit(s, e, d));
            }
        }
        m = ISO_DATE.matcher(text);
        while (m.find()) {
            add(hits, m, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), (s, e, d) -> new Hit(s, e, d));
        }
        m = DAY_MONTH.matcher(text);
        while (m.find()) {
            Integer month = MONTHS.get(m.group(2).toLowerCase(Locale.ROOT));
            int day = Integer.parseInt(m.group(1));
            int year = m.group(3) != null ? Integer.parseInt(m.group(3)) : nextYear(today, month, day);
            add(hits, m, year, month, day, (s, e, d) -> new Hit(s, e, d));
        }
        m = MONTH_DAY.matcher(text);
        while (m.find()) {
            Integer month = MONTHS.get(m.group(1).toLowerCase(Locale.ROOT));
            int day = Integer.parseInt(m.group(2));
            int year = m.group(3) != null ? Integer.parseInt(m.group(3)) : nextYear(today, month, day);
            add(hits, m, year, month, day, (s, e, d) -> new Hit(s, e, d));
        }
        hits.sort((x, y) -> Integer.compare(x.start(), y.start()));
        for (Hit h : hits) {
            if (inside(spans, h.start())) {
                continue;
            }
            spans.add(new int[]{h.start(), h.end()});
            if (dates.size() < MAX_EACH) {
                dates.add(new Fact<>("D" + (dates.size() + 1), h.date(), context(text, h.start())));
            }
        }
    }

    private interface HitMaker<H> {
        H make(int start, int end, LocalDate date);
    }

    private static <H> void add(List<H> hits, Matcher m, int year, Integer month, int day, HitMaker<H> maker) {
        if (month == null || year < 2000 || year > 2100) {
            return;
        }
        try {
            hits.add(maker.make(m.start(), m.end(), LocalDate.of(year, month, day)));
        } catch (DateTimeException e) {
            // kein gültiges Datum, etwa 31.02.
        }
    }

    private static int nextYear(LocalDate today, Integer month, int day) {
        if (month == null) {
            return today.getYear();
        }
        try {
            LocalDate thisYear = LocalDate.of(today.getYear(), month, day);
            return thisYear.isBefore(today.minusDays(30)) ? today.getYear() + 1 : today.getYear();
        } catch (DateTimeException e) {
            return today.getYear();
        }
    }

    private static boolean inside(List<int[]> spans, int pos) {
        return spans.stream().anyMatch(s -> pos >= s[0] && pos < s[1]);
    }

    /** Die Zeile um eine Fundstelle, gekürzt – damit das Modell sieht, wofür ein Wert steht. */
    static String context(String text, int pos) {
        int start = text.lastIndexOf('\n', pos) + 1;
        int end = text.indexOf('\n', pos);
        return clip(text.substring(start, end < 0 ? text.length() : end));
    }

    private static String clip(String line) {
        String l = line.replaceAll("\\s+", " ").trim();
        return l.length() > 120 ? l.substring(0, 120) : l;
    }

    /** Der im Text eindeutig als Gesamtpreis beschriftete Betrag. */
    public java.util.Optional<Amount> total() {
        return java.util.Optional.ofNullable(total);
    }

    public List<Fact<LocalDate>> dates() {
        return dates;
    }

    public List<Fact<LocalTime>> times() {
        return times;
    }

    public List<Fact<Amount>> amounts() {
        return amounts;
    }

    public List<Fact<String>> airports() {
        return airports;
    }

    public List<Fact<String>> flights() {
        return flights;
    }

    public List<Fact<String>> trains() {
        return trains;
    }

    public List<Fact<String>> references() {
        return references;
    }

    /** Wert zu einer Kennung, z. B. „D2“; leer bei unbekannter oder fremder Kennung. */
    public static <T> java.util.Optional<T> pick(List<Fact<T>> facts, String id) {
        if (id == null) {
            return java.util.Optional.empty();
        }
        String wanted = id.trim().toUpperCase(Locale.ROOT);
        return facts.stream().filter(f -> f.id().equals(wanted)).map(Fact::value).findFirst();
    }
}
