package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.menus.MenuPrices;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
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
 * Flugnummern, Zugnummern, Buchungsnummern. An ihnen misst {@link BookingEvidence}, was das Sprachmodell gelesen hat.
 */
public final class BookingFacts {

    static final int MAX_EACH = 200;

    public record Fact<T>(T value, String context) {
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
    private static final Pattern NUMERIC_DATE = Pattern.compile("(?<![\\d./-])(\\d{1,2})([./-])(\\d{1,2})\\2(\\d{4}|\\d{2})(?!\\d)");
    private static final Pattern ISO_DATE = Pattern.compile("(?<!\\d)(\\d{4})[-/](\\d{2})[-/](\\d{2})(?!\\d)");
    private static final Pattern DAY_MONTH = Pattern.compile("(?iu)(?<!\\d)(\\d{1,2})(?:\\.|er|º|°|st|nd|rd|th)?[\\s-]*(?:de\\s+)?" + MONTH + "(?:[\\s-]*(?:del?\\s+)?'?(\\d{4}|\\d{2}(?![\\d:.])))?(?![\\p{L}])");
    private static final Pattern MONTH_DAY = Pattern.compile("(?iu)(?<![\\p{L}])" + MONTH + "\\s+(\\d{1,2})(?:st|nd|rd|th)?,?(?:\\s+(\\d{4}))?(?![\\d:])");
    /** 14:30, 2:30 pm oder 14.30 Uhr – ein Punkt nur mit „Uhr“, sonst wäre jeder Preis wie 12.50 eine Uhrzeit. */
    private static final Pattern TIME = Pattern.compile("(?i)(?<![\\d:.,])([01]?\\d|2[0-3])(?::([0-5]\\d)(?:\\s*(am|pm|a\\.m\\.|p\\.m\\.))?|\\.([0-5]\\d)\\s*Uhr|\\s?h\\s?([0-5]\\d)(?!\\s?m)|\\s*Uhr"
            + "|(?:am|\\s?(?:pm|p\\.m\\.|a\\.m\\.))(?!\\p{L}))(?![\\d:])");
    /** Davor steht eine Dauer, keine Uhrzeit: „Durée 2h30“, „Flugdauer: 2 h 15“. */
    private static final Pattern DURATION = Pattern.compile("(?iu)(dauer|dur[ée]e|duraci[óo]n|durata|dura[çc][ãa]o|duration|fahrzeit|flugzeit)[^\\d\\n]{0,15}$");
    /** Wochentag direkt vor einem Datum: „Fr., 14.05.“, „Saturday, 3 July“. */
    private static final Pattern WEEKDAY = Pattern.compile("(?iu)(?<!\\p{L})(mo(?:n(?:tag|day)?)?|di(?:enstag)?|tue(?:s(?:day)?)?|mi(?:ttwoch)?|wed(?:nesday)?|do(?:nnerstag)?|thu(?:r(?:s(?:day)?)?)?|"
            + "fr(?:i(?:day)?|eitag)?|sa(?:t(?:urday)?|mstag)?|so(?:nntag|nnabend)?|sun(?:day)?)[.,]*\\s*(?:den\\s+|the\\s+)?$");
    private static final Pattern SHORT_DATE = Pattern.compile("(?<![\\d.])(\\d{1,2})\\.(\\d{1,2})\\.(?!\\d)");
    private static final Pattern IATA = Pattern.compile("(?<![A-Za-z])([A-Z]{3})(?![A-Za-z])");
    private static final Pattern FLIGHT = Pattern.compile("(?<![A-Za-z0-9])([A-Z][A-Z0-9]|[0-9][A-Z])\\s?(\\d{1,4})(?![0-9])");
    /** Zuggattung und Nummer: ICE 578, RJX 63, TGV 9576, Frecciarossa-Kürzel FR 9541, Shinkansen „Nozomi 21“. */
    private static final Pattern TRAIN = Pattern.compile("(?<![\\p{L}\\d])(ICE|ECE|EC|IC|IRE|IR|RE|RB|EN|NJ|RJX|RJ|TGV|OUIGO|EST|FR|FA|FB|AVE|ALVIA|AVLO|TER|SJ|"
            + "Nozomi|Hikari|Kodama|Hayabusa|Hayate|Yamabiko|Nasuno|Komachi|Tsubasa|Toki|Tanigawa|Kagayaki|Hakutaka|Tsurugi|Asama|"
            + "Sakura|Mizuho|Tsubame|Kamome|Haruka|Narita Express|N'EX)\\s?(\\d{1,5})(?![\\d\\p{Lu}])");
    private static final Pattern RAIL_LINE = Pattern.compile("(?i).*(zug|bahn|gleis|wagen|sitzplatz|platz|abfahrt|ankunft|train|"
            + "coach|car |seat|platform|departure|arrival|shinkansen|reserv|fahrt|ticket|hbf|bahnhof|station|gare|号).*");
    /**
     * So sehen Buchungsnummern aus: „X7K9PQ“, „RG558201“, „2027-0391“, „4821.339.112“ (Booking.com), „NT 90317“,
     * „312 554 7081“. Nur Großbuchstaben und Ziffern, damit kein gewöhnliches Wort dazugehört.
     */
    private static final String CODE = "([A-Z]{2,4}\\s\\d{3,}(?!\\d|[.,:]\\d)|\\d{3,5}(?:\\s\\d{3,5}){1,4}(?!\\d|[.,:]\\d)|[A-Z0-9](?:[A-Z0-9-]|[./](?=\\d)){3,24})(?![\\p{Ll}])";
    /** Zwischen Beschriftung und Nummer: „Buchungscode für den Check-in: …“, „Reservierungs-Nr.: …“, „Buchungs-/Rechnungsnummer: …“. */
    private static final String GAP = "(?iu:[\\s-]*(?:nummer|nr\\.?|no\\.?|number|num[ée]ro|n[úu]mero|n\\s?[°º]|id|code|#))?(?:[\\p{L} -]{0,30}:)?[\\s:#.]{0,4}";
    /** Beschriftungen einer Buchungsnummer, die verlässlichste Gruppe zuerst. */
    private static final List<Pattern> REFERENCES = List.of(
            reference("buchungs-?(?:nummer|code|referenz|kennung|nr\\.?)|buchungs-?\\s?/\\s?rechnungsnummer|booking[ -]?(?:reference|number|code|id|no\\.?|ref\\.?)|"
                    + "pnr|record locator|confirmation[ -]?(?:number|code|no\\.?)|best[äa]tigungs-?\\s?(?:nummer|code|nr\\.?)|localizador|"
                    + "r[ée]f[ée]rence(?: de)?(?: la)? r[ée]servation|(?:num[ée]ro|n[úu]mero|numero|c[óo]digo|codice|n[°º])\\s(?:d[ei]\\s)?(?:la\\s)?(?:r[ée]servation|dossier|reserva|prenotazione|encomenda)"),
            reference("reservierungs-?(?:nummer|code|nr\\.?)|reservierung|reservation(?:[ -]?(?:number|code|no\\.?|id))?|r[ée]servation|reserva|prenotazione|itinerary"),
            reference("vorgangs-?(?:nummer|nr\\.?)|vorgang|auftrags-?(?:nummer|nr\\.?)|auftrag|order(?:[ -]?(?:number|no\\.?|id))?|bestell(?:ung|-?nummer|-?nr\\.?)|commande|pedido|ordine|encomenda|dossier|"
                    + "buchungsbest[äa]tigung|reisebest[äa]tigung|buchung|booking"),
            reference("rechnungs-?(?:nummer|nr\\.?)|invoice(?:[ -]?(?:number|no\\.?))?|fahrschein(?:-?(?:nummer|nr\\.?))?|e?-?ticket[ -]?(?:nummer|number|nr\\.?|no\\.?)|voucher(?:[ -]?(?:nummer|number|nr\\.?|no\\.?))?"));
    /** Großgeschriebene Überschriften einer Tabelle sind keine Buchungsnummern. */
    private static final Pattern HEADING = Pattern.compile("DATUM|ABFLUG|ANKUNFT|STATUS|NUMMER|PREIS|HOTEL|BETRAG|SUMME|REISE|TOTAL|PRICE|NAME|GUEST|GAST|FLIGHT|FLUEGE|HINFLUG|FAHRT|CONFIRMED|DETAILS|TICKET|TICKETS|KUNDE|SEITE");

    private static Pattern reference(String labels) {
        return Pattern.compile("(?<!\\p{L})(?iu:" + labels + ")(?!\\p{Ll})" + GAP + CODE);
    }

    /** Beschriftung direkt vor dem Betrag, der insgesamt zu zahlen ist – nicht „Zwischensumme“ oder „Sous-total“. */
    private static final Pattern TOTAL = Pattern.compile("(?iu)(?<![\\p{L}-])(?<!sub\\s)(?:gesamt(?:preis|betrag|summe|kosten)?|endbetrag|endpreis|"
            + "rechnungsbetrag|zahlbetrag|buchungsbetrag|reisepreis|mietpreis|fahrpreis|flugpreis|(?:prix|montant|precio|importe|prezzo|importo|preço|valor|grand|amount)\\s+total[e]?|"
            + "total[e]?(?:\\s+(?:price|amount|cost|paid|due|pay[ée]e?|pagado|pagato|pago|ttc|general|général))?)"
            + "(?!\\s*(?:d[eio]s?\\s+)?(?:steuer|tax|geb[üu]hr|fees|impuesto|tasse))"
            + "(?:(?!(?<!\\p{L})(?:pro|per|par|por|je)(?!\\p{L}))[^\\d\\n,;]){0,30}$");
    /** „Fahrpreis 49,90 € pro Person“ ist nicht der Preis der Buchung. */
    private static final Pattern PER_UNIT = Pattern.compile("(?iu)^[\\s*]*(?:/|(?:pro|je|per|par|por)(?!\\p{L}))\\s*(?:p\\.?|pers|person|nacht|n[äa]cht|tag|night|day|nuit|jour|noche|d[íi]a|kopf|erwachsene|adult)|(?iu)^\\s*p\\.\\s?p\\.");
    /** Dahinter geht es mit „– 14:20“ weiter: „Voraussichtliche Flugzeit: 12:45 – 14:20 Uhr“ nennt doch Uhrzeiten. */
    private static final Pattern RANGE = Pattern.compile("^\\s*(?:Uhr\\s*)?(?:-|–|—|bis|to)\\s*\\d{1,2}[:.]\\d{2}");
    /** Drei Großbuchstaben, die in Bestätigungen oft vorkommen, aber keine Flughäfen meinen. */
    private static final Set<String> NOT_AIRPORTS = Set.of("EUR", "USD", "GBP", "CHF", "JPY", "SEK", "NOK", "DKK", "PLN",
            "CZK", "HUF", "TRY", "AED", "THB", "PDF", "THE", "AND", "FOR", "VAT", "TAX", "PNR", "UTC", "GMT", "CET", "CEST",
            "MEZ", "MESZ", "ESTA", "IBAN", "BIC", "NEW", "TEL", "FAX", "WWW", "COM", "APP", "UHR", "NUR", "PER", "MIT",
            "VON", "BIS", "DER", "DIE", "DAS", "UND", "ODER", "ADT", "CHD", "INF", "OK", "ID", "NR", "SIE", "IHR", "FLUG",
            "ICE", "TGV", "RJX", "IRE", "AVE", "EST", "ZUG", "BUS", "DB", "SBB", "OBB", "JR");

    private final List<Fact<LocalDate>> dates;
    private final Set<LocalDate> oddWeekdays;
    private final List<Fact<LocalTime>> times;
    private final List<Fact<Amount>> amounts;
    private final Amount total;
    private final List<Fact<String>> airports;
    private final List<Fact<String>> flights;
    private final List<Fact<String>> trains;
    private final List<Fact<String>> references;

    private BookingFacts(List<Fact<LocalDate>> dates, Set<LocalDate> oddWeekdays, List<Fact<LocalTime>> times, List<Fact<Amount>> amounts, Amount total,
                         List<Fact<String>> airports, List<Fact<String>> flights, List<Fact<String>> trains,
                         List<Fact<String>> references) {
        this.dates = dates;
        this.oddWeekdays = oddWeekdays;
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
        Set<LocalDate> oddWeekdays = new HashSet<>();
        collectDates(text, today, dates, dateSpans, oddWeekdays);

        List<Fact<LocalTime>> times = new ArrayList<>();
        Matcher t = TIME.matcher(text);
        while (t.find() && times.size() < MAX_EACH) {
            if (inside(dateSpans, t.start()) || DURATION.matcher(text.substring(Math.max(0, t.start() - 40), t.start())).find()
                    && !RANGE.matcher(text.substring(t.end(), Math.min(text.length(), t.end() + 20))).find()) {
                continue;
            }
            int hour = Integer.parseInt(t.group(1));
            String minutes = t.group(2) != null ? t.group(2) : t.group(4) != null ? t.group(4) : t.group(5) != null ? t.group(5) : "0";
            // „3 pm“ und „10am“ ohne Minuten; „14 am 20.12.“ ist deutsch und keine Uhrzeit
            boolean bare = t.group().matches("(?i)\\d+\\s?[ap]\\.?m\\.?");
            String half = t.group(3) != null || bare ? t.group().replaceAll("[\\d:.\\s]", "").toLowerCase(Locale.ROOT) : "";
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
                times.add(new Fact<>(time, context(text, t.start())));
            }
        }

        List<Fact<Amount>> amounts = new ArrayList<>();
        Amount total = collectAmounts(text, amounts);

        List<Fact<String>> airports = new ArrayList<>();
        Matcher a = IATA.matcher(text);
        while (a.find() && airports.size() < MAX_EACH) {
            String code = a.group(1);
            if (!NOT_AIRPORTS.contains(code) && airports.stream().noneMatch(f -> f.value().equals(code)) && isAirport.test(code)) {
                airports.add(new Fact<>(code, context(text, a.start())));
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
                flights.add(new Fact<>(number, line));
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
                trains.add(new Fact<>(number, line));
            }
        }

        List<Fact<String>> references = new ArrayList<>();
        for (Pattern labels : REFERENCES) {
            collectReferences(text, labels.matcher(text), dateSpans, references);
        }
        return new BookingFacts(dates, oddWeekdays, times, amounts, total, airports, flights, trains, references);
    }

    /** „ICE 578“ aus einer Angabe wie „ICE 578 (Wagen 12)“; {@code null}, wenn es keine Zuggattung mit Nummer ist wie „ICE7QK“. */
    static String trainNumber(String value) {
        Matcher m = TRAIN.matcher(value == null ? "" : value);
        return m.find() ? m.group(1) + " " + m.group(2) : null;
    }

    private static void collectReferences(String text, Matcher r, List<int[]> dateSpans, List<Fact<String>> references) {
        while (r.find() && references.size() < 8) {
            String ref = r.group(1).replaceAll("[-./]+$", "");
            if (!isReference(ref) || inside(dateSpans, r.start(1))) {
                continue;
            }
            if (references.stream().noneMatch(x -> x.value().equals(ref))) {
                references.add(new Fact<>(ref, context(text, r.start())));
            }
        }
    }

    /** Eine Buchungsnummer hat mindestens vier Zeichen und eine Ziffer; nur aus Buchstaben gibt es sie mit fünf bis acht (PNR). */
    static boolean isReference(String value) {
        return value != null && value.length() >= 4 && value.length() <= 30 && !HEADING.matcher(value).matches()
                && (value.matches("[A-Z0-9][A-Z0-9 ./-]*") && value.matches(".*\\d.*") || value.matches("[A-Z]{5,8}"))
                && !value.matches("\\d{1,2}[./-]\\d{1,2}[./-](\\d{4}|\\d{2})?|(19|20)\\d{2}");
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
                if (TOTAL.matcher(label).find() && !PER_UNIT.matcher(line.substring(price.end())).find() && totals.stream().noneMatch(t -> same(t, amount))) {
                    totals.add(amount);
                }
                // bei nur einem Betrag mit dem Rest der Zeile: „120,00 € pro Nacht“
                String context = clip(label + line.substring(price.start(), prices.size() == 1 ? line.length() : price.end()));
                if (amounts.size() < MAX_EACH && amounts.stream().noneMatch(a -> a.context().equals(context))) {
                    amounts.add(new Fact<>(amount, context));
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

    private static void collectDates(String text, LocalDate today, List<Fact<LocalDate>> dates, List<int[]> spans, Set<LocalDate> oddWeekdays) {
        record Hit(int start, int end, LocalDate date) {
        }
        List<Hit> hits = new ArrayList<>();
        boolean monthFirst = monthFirst(text);
        Matcher m = NUMERIC_DATE.matcher(text);
        while (m.find()) {
            int first = Integer.parseInt(m.group(1));
            int second = Integer.parseInt(m.group(3));
            boolean us = monthFirst && "/".equals(m.group(2));
            add(hits, m, year(m.group(4), text, m.start(), today, second, first), us ? first : second, us ? second : first, (s, e, d) -> new Hit(s, e, d));
        }
        m = SHORT_DATE.matcher(text);
        while (m.find()) {
            int month = Integer.parseInt(m.group(2));
            int day = Integer.parseInt(m.group(1));
            if (month >= 1 && month <= 12) {
                add(hits, m, year(null, text, m.start(), today, month, day), month, day, (s, e, d) -> new Hit(s, e, d));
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
            int year = year(m.group(3), text, m.start(), today, month, day);
            add(hits, m, year, month, day, (s, e, d) -> new Hit(s, e, d));
        }
        m = MONTH_DAY.matcher(text);
        while (m.find()) {
            Integer month = MONTHS.get(m.group(1).toLowerCase(Locale.ROOT));
            int day = Integer.parseInt(m.group(2));
            int year = year(m.group(3), text, m.start(), today, month, day);
            add(hits, m, year, month, day, (s, e, d) -> new Hit(s, e, d));
        }
        hits.sort((x, y) -> Integer.compare(x.start(), y.start()));
        for (Hit h : hits) {
            if (inside(spans, h.start())) {
                continue;
            }
            spans.add(new int[]{h.start(), h.end()});
            DayOfWeek weekday = weekday(text, h.start());
            if (weekday != null && weekday != h.date().getDayOfWeek()) {
                oddWeekdays.add(h.date());
            }
            if (dates.size() < MAX_EACH) {
                dates.add(new Fact<>(h.date(), context(text, h.start())));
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

    /** „06/15/2027“: Steht irgendwo an zweiter Stelle eine Zahl über 12, nennt der Beleg den Monat zuerst. */
    private static boolean monthFirst(String text) {
        Matcher m = NUMERIC_DATE.matcher(text);
        while (m.find()) {
            if ("/".equals(m.group(2)) && Integer.parseInt(m.group(3)) > 12 && Integer.parseInt(m.group(1)) <= 12) {
                return true;
            }
        }
        return false;
    }

    /**
     * Das Jahr eines Datums. Fehlt es im Text, gilt der nächste solche Tag ab heute; steht der Wochentag davor („Fr., 14.05.“),
     * das nächste Jahr, in dem er stimmt.
     */
    private static int year(String written, String text, int start, LocalDate today, Integer month, int day) {
        if (written != null) {
            int year = Integer.parseInt(written);
            return year < 100 ? 2000 + year : year;
        }
        if (month == null) {
            return today.getYear();
        }
        DayOfWeek weekday = weekday(text, start);
        int next = today.getYear();
        for (int year = today.getYear(); year <= today.getYear() + 3; year++) {
            try {
                LocalDate date = LocalDate.of(year, month, day);
                if (date.isBefore(today.minusDays(30))) {
                    next = year + 1;
                } else if (weekday == null) {
                    return year;
                } else if (date.getDayOfWeek() == weekday) {
                    return year;
                }
            } catch (DateTimeException e) {
                next = Math.max(next, year + 1); // 29.02. gibt es nicht jedes Jahr
            }
        }
        return next;
    }

    /** Der Wochentag, der direkt vor einem Datum steht. */
    private static DayOfWeek weekday(String text, int start) {
        Matcher m = WEEKDAY.matcher(text.substring(Math.max(0, start - 18), start));
        if (!m.find()) {
            return null;
        }
        String day = m.group(1).toLowerCase(Locale.ROOT);
        return switch (day.substring(0, 2)) {
            case "mo" -> DayOfWeek.MONDAY;
            case "di", "tu" -> DayOfWeek.TUESDAY;
            case "mi", "we" -> DayOfWeek.WEDNESDAY;
            case "do", "th" -> DayOfWeek.THURSDAY;
            case "fr" -> DayOfWeek.FRIDAY;
            case "sa" -> DayOfWeek.SATURDAY;
            default -> day.startsWith("sonnabend") ? DayOfWeek.SATURDAY : DayOfWeek.SUNDAY;
        };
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

    static String clip(String line) {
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

    /** Daten, vor denen ein anderer Wochentag steht, als der Kalender sagt – meist hat sich die Texterkennung verlesen. */
    public Set<LocalDate> oddWeekdays() {
        return oddWeekdays;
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
}
