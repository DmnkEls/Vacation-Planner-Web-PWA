package com.dmnkels.vacationplanner.integrations.restaurants;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Öffnungszeiten aus OpenStreetMap ({@code opening_hours}) – so weit die übliche Teilmenge reicht: Tageslisten und
 * -bereiche (Mo-Fr, Th-Mo, Sa, auch „So“), beliebig viele Zeitfenster je Gruppe, Gruppen durch „;“ getrennt, Fenster
 * über Mitternacht, „off“/„closed“, „24/7“. Alles andere (Jahreszeiten, Feiertagsregeln allein, Sonnenaufgang,
 * offenes Ende mit Zusatzbedingungen) gilt als nicht auswertbar: {@link #parse} liefert dann {@code null}, und die
 * Oberfläche zeigt den Text ungeprüft an, statt falsch zu behaupten, etwas sei offen oder zu.
 * <p>
 * Feiertage kennt die Auswertung nicht: {@code PH} wird aus Tageslisten herausgerechnet („Su,PH off“ wirkt also
 * sonntags, an Feiertagen bleibt der reguläre Wochentag). Deshalb stimmt „jetzt geöffnet“ an Feiertagen nicht
 * immer – die rohen Öffnungszeiten stehen immer daneben.
 */
public final class OpeningHours {

    private static final Pattern DAY_LIST = Pattern.compile(
            "^(?:Mo|Tu|We|Th|Fr|Sa|Su|PH)(?:-(?:Mo|Tu|We|Th|Fr|Sa|Su|PH))?(?:,(?:Mo|Tu|We|Th|Fr|Sa|Su|PH)(?:-(?:Mo|Tu|We|Th|Fr|Sa|Su|PH))?)*$");
    private static final Pattern RANGE = Pattern.compile("^(\\d{1,2}):(\\d{2})-(\\d{1,2}):(\\d{2})$");
    private static final Pattern OPEN_END = Pattern.compile("^(\\d{1,2}):(\\d{2})\\+$");
    /** Regeln trennt „;“ – oder ein Komma nach einer Uhrzeit, wenn danach wieder Tage kommen („…-19:00,Sa 10:00-…“). */
    private static final Pattern RULES = Pattern.compile(";|(?<=\\d\\d|\\+|off|closed),(?=(?:Mo|Tu|We|Th|Fr|Sa|Su|PH)\\b)");
    private static final Pattern QUOTED = Pattern.compile("\"[^\"]*\"");

    /** Immer geöffnet („24/7“). */
    public static final OpeningHours ALWAYS_OPEN = new OpeningHours(List.of(
            new Rule(EnumSet.allOf(DayOfWeek.class), List.of(new Range(0, 24 * 60)), false)), true);

    private final List<Rule> rules;
    private final boolean alwaysOpen;

    private OpeningHours(List<Rule> rules, boolean alwaysOpen) {
        this.rules = rules;
        this.alwaysOpen = alwaysOpen;
    }

    /**
     * Liest eine opening_hours-Angabe. {@code null} bei leerer, fehlender oder nicht unterstützter Syntax –
     * Aufrufer dürfen dann keinen Status behaupten.
     */
    public static OpeningHours parse(String value) {
        if (value == null) {
            return null;
        }
        String normalized = QUOTED.matcher(value).replaceAll(" ")
                .replaceAll("\\bSo\\b", "Su")
                .replaceAll("\\s+", " ")
                .replaceAll(" ?, ?", ",")
                .trim();
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.equalsIgnoreCase("24/7")) {
            return ALWAYS_OPEN;
        }
        List<Rule> rules = new ArrayList<>();
        for (String part : RULES.split(normalized)) {
            Rule rule = parseRule(part.trim());
            if (rule == null) {
                return null;
            }
            rules.add(rule);
        }
        return new OpeningHours(List.copyOf(rules), false);
    }

    /** Offen an diesem Datum um diese Minute des Tages (0..1439)? */
    public boolean isOpenAt(LocalDate date, int minuteOfDay) {
        if (alwaysOpen) {
            return true;
        }
        LocalDate yesterday = date.minusDays(1);
        // „Su off“ nach „Mo-Su 10:00-22:00“: ein geschlossen-Regel hebt die eigenen Fenster dieses Tages auf –
        // aber nicht das Fenster, das vom Vortag über Mitternacht hineinreicht.
        boolean closedToday = rules.stream().anyMatch(r -> r.closed() && r.days().contains(date.getDayOfWeek()));
        boolean closedYesterday = rules.stream().anyMatch(r -> r.closed() && r.days().contains(yesterday.getDayOfWeek()));
        boolean open = false;
        for (Rule rule : rules) {
            if (rule.closed()) {
                continue;
            }
            if (!closedToday && rule.days().contains(date.getDayOfWeek())) {
                for (Range range : rule.ranges()) {
                    if (range.crossesMidnight() ? minuteOfDay >= range.start()
                            : minuteOfDay >= range.start() && minuteOfDay < range.end()) {
                        open = true;
                    }
                }
            }
            if (!closedYesterday && rule.days().contains(yesterday.getDayOfWeek())) {
                for (Range range : rule.ranges()) {
                    if (range.crossesMidnight() && minuteOfDay < range.end()) {
                        open = true;
                    }
                }
            }
        }
        return open;
    }

    private static Rule parseRule(String part) {
        if (part.isEmpty()) {
            return null;
        }
        String[] tokens = part.split(" ");
        int index = 0;
        Set<DayOfWeek> days = EnumSet.allOf(DayOfWeek.class);
        if (DAY_LIST.matcher(tokens[0]).matches()) {
            days = parseDays(tokens[0]);
            index = 1;
        }
        String rest = String.join(" ", java.util.Arrays.copyOfRange(tokens, index, tokens.length)).trim();
        if (rest.equalsIgnoreCase("off") || rest.equalsIgnoreCase("closed")) {
            return new Rule(days, List.of(), true);
        }
        if (days.isEmpty()) {
            // Nur Feiertage betroffen – ob heute einer ist, wissen wir nicht; die Regel wirkt nicht.
            return new Rule(days, List.of(), true);
        }
        List<Range> ranges = new ArrayList<>();
        for (String window : rest.split(",")) {
            Range range = parseWindow(window.trim());
            if (range == null) {
                return null;
            }
            ranges.add(range);
        }
        return new Rule(days, List.copyOf(ranges), false);
    }

    /** PH (Feiertag) entfällt – siehe Klassenkommentar. */
    private static Set<DayOfWeek> parseDays(String token) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String item : token.split(",")) {
            String[] bounds = item.split("-");
            if (bounds.length == 2) {
                DayOfWeek from = day(bounds[0]);
                DayOfWeek to = day(bounds[1]);
                if (from == null || to == null) {
                    continue;
                }
                for (DayOfWeek day = from; ; day = day.plus(1)) { // „Th-Mo“ geht über das Wochenende
                    days.add(day);
                    if (day == to) {
                        break;
                    }
                }
            } else {
                DayOfWeek day = day(bounds[0]);
                if (day != null) {
                    days.add(day);
                }
            }
        }
        return days;
    }

    private static DayOfWeek day(String code) {
        switch (code) {
            case "Mo": return DayOfWeek.MONDAY;
            case "Tu": return DayOfWeek.TUESDAY;
            case "We": return DayOfWeek.WEDNESDAY;
            case "Th": return DayOfWeek.THURSDAY;
            case "Fr": return DayOfWeek.FRIDAY;
            case "Sa": return DayOfWeek.SATURDAY;
            case "Su": return DayOfWeek.SUNDAY;
            default: return null; // PH
        }
    }

    private static Range parseWindow(String window) {
        Matcher range = RANGE.matcher(window);
        if (range.matches()) {
            int start = minutes(range.group(1), range.group(2));
            int end = minutes(range.group(3), range.group(4));
            if (start < 0 || end < 0 || start == end) {
                return null;
            }
            return new Range(start, end);
        }
        Matcher openEnd = OPEN_END.matcher(window);
        if (openEnd.matches()) {
            int start = minutes(openEnd.group(1), openEnd.group(2));
            if (start < 0) {
                return null;
            }
            return new Range(start, 24 * 60);
        }
        return null;
    }

    /** Minuten seit Mitternacht; -1 bei unsinniger Uhrzeit. „24:00“ ist als Ende erlaubt. */
    private static int minutes(String hours, String minutesText) {
        int h = Integer.parseInt(hours, 10);
        int m = Integer.parseInt(minutesText, 10);
        if (h > 24 || m > 59 || (h == 24 && m != 0)) {
            return -1;
        }
        return h * 60 + m;
    }

    private record Rule(Set<DayOfWeek> days, List<Range> ranges, boolean closed) {
    }

    /** [start, end) in Minuten; end &lt; start heißt: bis am nächsten Tag. */
    private record Range(int start, int end) {
        boolean crossesMidnight() {
            return end <= start;
        }
    }

    /** Deutsch, kurz: Wochentage und Zeitfenster so, wie sie Menschen lesen – für Tests und Debug-Ausgaben. */
    @Override
    public String toString() {
        if (alwaysOpen) {
            return "24/7";
        }
        StringBuilder sb = new StringBuilder();
        for (Rule rule : rules) {
            if (!sb.isEmpty()) {
                sb.append("; ");
            }
            if (rule.closed()) {
                sb.append("off");
                continue;
            }
            sb.append(rule.days().stream().map(d -> d.name().substring(0, 2)).toList());
            for (Range range : rule.ranges()) {
                sb.append(' ').append(String.format(Locale.ROOT, "%02d:%02d-%02d:%02d",
                        range.start() / 60, range.start() % 60, range.end() / 60, range.end() % 60));
            }
        }
        return sb.toString();
    }
}
