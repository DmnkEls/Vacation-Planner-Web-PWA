package com.dmnkels.vacationplanner.integrations.bookings;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * Flüge nach dem Satzbild lesen, ohne Sprachmodell: zwei Flughäfen in einer Zeile, dazu Zeiten und Flugnummer aus derselben
 * Zeile oder der daneben und das zuletzt genannte Datum. So sind Reisepläne von Airlines und Veranstaltern gesetzt. Es zählen nur
 * vollständige Flüge; was nicht in dieses Bild passt, liest das Modell allein.
 */
final class FlightRows {

    /** Weiter weg gehört ein Datum meist zu etwas anderem. */
    private static final int DATE_REACH = 7;
    private static final Pattern CODE = Pattern.compile("(?<![A-Za-z])([A-Z]{3})(?![A-Za-z])");
    private static final Pattern NUMBER = Pattern.compile("(?<![A-Za-z0-9])([A-Z][A-Z0-9]|[0-9][A-Z])\\s?(\\d{2,4})(?![\\d:.,])");
    private static final Pattern BETWEEN = Pattern.compile("\\s(?:-|–|—|>|→|»|nach|to)\\s");

    private record Places(String from, String to, boolean codes) {
    }

    /** Hinter der Ankunftszeit: „06:20 +1“ landet am nächsten Tag. */
    private static final Pattern DAYS_LATER = Pattern.compile("\\d{1,2}[:.]\\d{2}\\s*(?:Uhr|h)?\\s*\\(?\\+\\s?([12])(?!\\d)");

    /** @param later wie viele Tage nach dem Abflug die Zeile die Ankunft nennt; {@code 0}, wenn sie nichts dazu sagt */
    private record Line(Places places, List<String> codes, List<LocalTime> times, List<LocalDate> dates, String number, int later) {
    }

    private FlightRows() {
    }

    static List<BookingDraft.Flight> of(String text, LocalDate today, Predicate<String> isAirport) {
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            if (!raw.isBlank()) {
                lines.add(read(raw.strip(), today, isAirport));
            }
        }
        List<Integer> pairs = new ArrayList<>(IntStream.range(0, lines.size()).filter(i -> lines.get(i).places() != null).boxed().toList());
        List<BookingDraft.Flight> flights = new ArrayList<>();
        int[] times = nearest(lines, pairs, l -> l.times().size() >= 2);
        int[] numbers = nearest(lines, pairs, l -> l.number() != null);
        for (int k = 0; k < pairs.size(); k++) {
            Line line = lines.get(pairs.get(k));
            String number = numbers[k] < 0 ? null : lines.get(numbers[k]).number();
            if (times[k] < 0 || number == null && !line.places().codes()) {
                continue;
            }
            List<LocalTime> t = lines.get(times[k]).times();
            LocalDate day = day(lines, pairs.get(k));
            List<LocalDate> dates = lines.get(times[k]).dates();
            LocalDate arrives = day != null && lines.get(times[k]).later() > 0 ? day.plusDays(lines.get(times[k]).later())
                    : dates.size() == 2 && dates.getFirst().equals(day) ? dates.get(1) : null;
            add(flights, number, line.places(), day, t.get(0), arrives, t.get(1));
        }
        for (int i = 0; i + 1 < lines.size(); i++) {
            stacked(lines, i, flights);
        }
        return flights;
    }

    /** „Abflug München MUC 21 Nov 2027 21:55“ und in der nächsten Zeile „Ankunft Bangkok BKK 22 Nov 2027 14:20“. */
    private static void stacked(List<Line> lines, int i, List<BookingDraft.Flight> flights) {
        Line a = lines.get(i);
        Line b = lines.get(i + 1);
        if (a.codes().size() != 1 || b.codes().size() != 1 || a.codes().equals(b.codes()) || a.times().size() != 1 || b.times().size() != 1) {
            return;
        }
        String number = null;
        for (int near : new int[]{i, i + 1, i - 1, i + 2, i - 2}) {
            if (number == null && near >= 0 && near < lines.size()) {
                number = lines.get(near).number();
            }
        }
        add(flights, number, new Places(a.codes().getFirst(), b.codes().getFirst(), true), day(lines, i), a.times().getFirst(),
                b.dates().size() == 1 ? b.dates().getFirst() : null, b.times().getFirst());
    }

    private static void add(List<BookingDraft.Flight> flights, String number, Places places, LocalDate day, LocalTime departure,
                            LocalDate arrives, LocalTime arrival) {
        if (day == null) {
            return;
        }
        LocalDate departs = day;
        if (!flights.isEmpty()) {
            BookingDraft.Flight before = flights.getLast();
            // Anschlussflug ohne eigenes Datum: Er startet, nachdem der vorige gelandet ist
            if (before.to().equals(places.from()) && before.departureDate().equals(day)) {
                LocalDate landed = before.arrivalDate() != null ? before.arrivalDate()
                        : before.arrivalTime().isBefore(before.departureTime()) ? day.plusDays(1) : day;
                departs = departure.isBefore(before.arrivalTime()) ? landed.plusDays(1) : landed;
            }
        }
        BookingDraft.Flight flight = new BookingDraft.Flight(number, places.from(), places.to(), departs, departure,
                departs.equals(day) && BookingDraft.plausibleArrival(day, arrives) ? arrives : null, arrival);
        if (flights.stream().noneMatch(f -> f.from().equals(flight.from()) && f.to().equals(flight.to()) && f.departureTime().equals(departure))) {
            flights.add(flight);
        }
    }

    /**
     * Zu jeder Zeile mit zwei Flughäfen die Zeile, in der die gesuchte Angabe steht: sie selbst, sonst höchstens zwei davor oder
     * danach. Ob davor oder danach, ist im ganzen Beleg gleich – sonst bekäme ein Flug die Zeiten seines Nachbarn.
     */
    private static int[] nearest(List<Line> lines, List<Integer> pairs, Predicate<Line> has) {
        Function<int[], int[]> pick = offsets -> pairs.stream().mapToInt(i -> {
            for (int offset : offsets) {
                int at = i + offset;
                if (at >= 0 && at < lines.size() && has.test(lines.get(at))) {
                    return at;
                }
                if (offset != 0 && at >= 0 && at < lines.size() && lines.get(at).places() != null) {
                    return -1; // dahinter beginnt der nächste Flug
                }
            }
            return -1;
        }).toArray();
        int[] before = pick.apply(new int[]{0, -1, -2});
        int[] after = pick.apply(new int[]{0, 1, 2});
        return score(before) > score(after) ? before : after;
    }

    private static long score(int[] found) {
        return IntStream.of(found).filter(i -> i >= 0).distinct().count();
    }

    /** Das Datum der Zeile, sonst das letzte davor; bei „14.06. – 15.06.“ zählt der Abflugtag. */
    private static LocalDate day(List<Line> lines, int i) {
        for (int at = i; at >= Math.max(0, i - DATE_REACH); at--) {
            if (!lines.get(at).dates().isEmpty()) {
                return lines.get(at).dates().getFirst();
            }
        }
        return i + 1 < lines.size() && !lines.get(i + 1).dates().isEmpty() ? lines.get(i + 1).dates().getFirst() : null;
    }

    private static Line read(String line, LocalDate today, Predicate<String> isAirport) {
        BookingFacts facts = BookingFacts.of(line, today, isAirport);
        List<String> codes = new ArrayList<>();
        Matcher c = CODE.matcher(line);
        while (c.find()) {
            if (facts.airports().stream().anyMatch(a -> a.value().equals(c.group(1))) && !codes.contains(c.group(1))) {
                codes.add(c.group(1));
            }
        }
        Places places = codes.size() == 2 ? new Places(codes.get(0), codes.get(1), true) : codes.isEmpty() ? named(line) : null;
        Matcher n = NUMBER.matcher(line);
        String number = null;
        while (number == null && n.find()) {
            // „EUR 780“ oder „T3 12“ ist keine Flugnummer; ein Zug fliegt nicht
            if (BookingFacts.trainNumber(n.group()) == null) {
                number = n.group(1) + " " + n.group(2);
            }
        }
        Matcher later = DAYS_LATER.matcher(line);
        return new Line(places, codes, facts.times().stream().map(BookingFacts.Fact::value).toList(),
                facts.dates().stream().map(BookingFacts.Fact::value).toList(), number, later.find() ? Integer.parseInt(later.group(1)) : 0);
    }

    /** „Düsseldorf - Fuerteventura“: rechts und links vom Strich je ein bekannter Ort, höchstens vier Wörter lang. */
    private static Places named(String line) {
        Matcher m = BETWEEN.matcher(line);
        while (m.find()) {
            String[] left = line.substring(0, m.start()).split("\\s+");
            String[] right = line.substring(m.end()).split("\\s+");
            String from = null;
            String to = null;
            for (int words = Math.min(4, left.length); words > 0 && from == null; words--) {
                from = AirportNames.code(String.join(" ", List.of(left).subList(left.length - words, left.length))).orElse(null);
            }
            for (int words = Math.min(4, right.length); words > 0 && to == null; words--) {
                to = AirportNames.code(String.join(" ", List.of(right).subList(0, words))).orElse(null);
            }
            if (from != null && to != null && !from.equals(to)) {
                return new Places(from, to, false);
            }
        }
        return null;
    }
}
