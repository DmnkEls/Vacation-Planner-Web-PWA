package com.dmnkels.vacationplanner.integrations.bookings;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Feste Regeln für die Prüfansicht: welche gelesenen Angaben ein Mensch ansehen soll ({@link #hints}) und was vor dem
 * Eintragen vollständig sein muss ({@link #requireComplete}). Kein Sprachmodell – jeder Hinweis nennt seinen Grund.
 */
final class BookingDraftRules {

    /** {@code field} nennt die Angabe (z. B. {@code flights.0.arrivalTime}); leer gilt der Hinweis für den ganzen Beleg. */
    record Hint(String field, String message) {
    }

    private static final int MAX_ENTRIES = 20;
    private static final int MAX_LENGTH = 200;
    static final String NOT_IN_TEXT = "Steht so nicht im Beleg";
    static final String MISSING = "Nicht gefunden, bitte ergänzen";
    /** „Wurde storniert“, aber nicht die Bedingung „kann bis 24 Stunden vorher storniert werden“. */
    private static final Pattern CHANGED = Pattern.compile("(?iu)(?:storniert|umgebucht|entfällt|annulliert|cancell?ed|rebooked|annul[ée]e?s?(?!\\p{L})|(?:cancel|anul)ad[oa]s?(?!\\p{L})|"
            + "annullat[oaei]|geannuleerd)(?<!(?<!\\p{L})(?:kann|können|falls|wenn|can|may|if|peut|peuvent|puede|pueden|può|possono|pode|podem|kan|kunnen)\\s[^.\\n]{0,90})");
    private static final Pattern PENDING = Pattern.compile("(?iu)warteliste|wait(?:ing)?[ -]?list|liste d.attente|lista de espera|lista d.attesa|wachtlijst|"
            + "noch (?:nicht bestätigt|nichts gebucht)|not (?:yet )?(?:been )?confirmed");

    private static final DateTimeFormatter OPEN_DAY = DateTimeFormatter.ofPattern("d. MMMM", Locale.GERMAN);

    private BookingDraftRules() {
    }

    /** Ein Tag mit Uhrzeit seit Beginn der Reise, zu dem es keinen Eintrag gibt. {@code line}: seine Zeile im Beleg */
    record OpenDay(LocalDate date, int line) {
    }

    /**
     * Was beim Lesen übersehen wurde: ein Ausflug neben Flug oder Hotel, die Rückfahrt oder ein zweites Hotel. Die Uhrzeit steht
     * beim Datum oder in der Zeile darunter, wenn die kein eigenes Datum hat. Eine Kreuzfahrt nennt für jeden Hafen Zeiten, das
     * sind keine Buchungen.
     */
    static List<OpenDay> openDays(BookingDraft d, String text, BookingFacts facts) {
        List<OpenDay> open = new ArrayList<>();
        if (text == null || d.isEmpty() || facts.dates().stream().noneMatch(f -> d.leavesOpen(f.value())) || StayHints.isCruise(text)) {
            return open;
        }
        List<String> lines = text.lines().map(BookingFacts::clip).toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String next = i + 1 < lines.size() ? lines.get(i + 1) : "";
            boolean below = !next.isEmpty() && facts.dates().stream().noneMatch(f -> f.context().equals(next)) && facts.amounts().stream().noneMatch(f -> f.context().equals(line));
            if (facts.times().stream().noneMatch(t -> t.context().equals(line) || below && t.context().equals(next))) {
                continue;
            }
            for (BookingFacts.Fact<LocalDate> day : facts.dates()) {
                if (day.context().equals(line) && d.leavesOpen(day.value()) && open.stream().noneMatch(o -> o.date().equals(day.value()))) {
                    open.add(new OpenDay(day.value(), i));
                }
            }
        }
        return open;
    }

    static List<Hint> hints(BookingDraft d, String text, LocalDate readOn) {
        List<Hint> out = new ArrayList<>();
        String haystack = squeeze(text);
        BookingFacts facts = BookingFacts.of(text == null ? "" : text, readOn, code -> false);
        if (text != null && !BookingExcerpt.of(text).complete()) {
            out.add(new Hint("", "Der Beleg ist lang und wurde nur zum Teil ausgewertet. Bitte prüfen, ob eine Buchung fehlt."));
        }
        if (text != null && CHANGED.matcher(text).find()) {
            out.add(new Hint("", "Im Beleg steht etwas von einer Änderung oder Stornierung."));
        }
        if (text != null && PENDING.matcher(text).find()) {
            out.add(new Hint("", "Laut Beleg ist das noch nicht fest gebucht."));
        }
        List<OpenDay> open = openDays(d, text, facts);
        if (!open.isEmpty()) {
            out.add(new Hint("", (open.size() == 1 ? "Im Beleg steht noch ein Termin" : "Im Beleg stehen noch " + open.size() + " Termine") + " ohne Eintrag: "
                    + String.join(", ", open.stream().limit(4).map(o -> OPEN_DAY.format(o.date())).toList()) + (open.size() > 4 ? " …" : "")));
        }
        for (int i = 0; i < d.flights().size(); i++) {
            BookingDraft.Flight f = d.flights().get(i);
            String p = "flights." + i + ".";
            if (f.number() == null) {
                out.add(new Hint(p + "number", "Keine Flugnummer gefunden"));
            } else {
                literal(out, p + "number", f.number(), haystack);
            }
            airport(out, p + "from", f.from(), text);
            airport(out, p + "to", f.to(), text);
            day(out, p + "departureDate", f.departureDate(), readOn, facts);
            present(out, p + "departureTime", f.departureTime());
            present(out, p + "arrivalTime", f.arrivalTime());
            overnight(out, p + "arrivalDate", f.departureDate(), f.departureTime(), f.arrivalDate(), f.arrivalTime(), facts);
            for (int k = 0; k < i; k++) {
                BookingDraft.Flight other = d.flights().get(k);
                if (f.number() != null && f.number().equals(other.number())) {
                    out.add(new Hint(p + "number", "Gleiche Flugnummer wie Flug " + (k + 1)));
                    break;
                }
                if (f.departureDate() != null && f.departureTime() != null && f.departureDate().equals(other.departureDate())
                        && f.departureTime().equals(other.departureTime())) {
                    out.add(new Hint(p + "departureDate", "Gleicher Abflug wie Flug " + (k + 1)));
                    break;
                }
            }
        }
        for (int i = 0; i < d.journeys().size(); i++) {
            BookingDraft.Journey j = d.journeys().get(i);
            String p = "journeys." + i + ".";
            literal(out, p + "number", j.number(), haystack);
            literal(out, p + "from", j.from(), haystack);
            literal(out, p + "to", j.to(), haystack);
            day(out, p + "departureDate", j.departureDate(), readOn, facts);
            present(out, p + "departureTime", j.departureTime());
            present(out, p + "arrivalTime", j.arrivalTime());
            overnight(out, p + "arrivalDate", j.departureDate(), j.departureTime(), j.arrivalDate(), j.arrivalTime(), facts);
        }
        if (d.stay() != null) {
            stay(out, d.stay(), text, haystack, readOn, facts);
        }
        for (int i = 0; i < d.tickets().size(); i++) {
            BookingDraft.Ticket t = d.tickets().get(i);
            literal(out, "tickets." + i + ".title", t.title(), haystack);
            literal(out, "tickets." + i + ".place", t.place(), haystack);
            day(out, "tickets." + i + ".date", t.date(), readOn, facts);
        }
        if (d.car() != null) {
            day(out, "car.pickupDate", d.car().pickupDate(), readOn, facts);
            day(out, "car.returnDate", d.car().returnDate(), readOn, facts);
            if (d.car().pickupTime() == null) {
                out.add(new Hint("car.pickupTime", "Uhrzeit fehlt, sonst gilt 10:00"));
            }
            if (d.car().returnTime() == null) {
                out.add(new Hint("car.returnTime", "Uhrzeit fehlt, sonst gilt 10:00"));
            }
        }
        reference(out, d, haystack, facts);
        return out;
    }

    private static void stay(List<Hint> out, BookingDraft.Stay s, String text, String haystack, LocalDate readOn, BookingFacts facts) {
        if (s.name() == null) {
            out.add(new Hint("stay.name", MISSING));
        } else if (!StayHints.isCruise(text) || !s.name().startsWith("Kreuzfahrt")) {
            literal(out, "stay.name", s.name(), haystack);
        }
        literal(out, "stay.address", s.address(), haystack);
        day(out, "stay.checkInDate", s.checkInDate(), readOn, facts);
        day(out, "stay.checkOutDate", s.checkOutDate(), readOn, facts);
        if (s.checkInDate() == null || s.checkOutDate() == null) {
            return;
        }
        long nights = ChronoUnit.DAYS.between(s.checkInDate(), s.checkOutDate());
        if (nights > 40) {
            out.add(new Hint("stay.checkOutDate", "Mehr als 40 Nächte"));
        }
        Set<Long> written = nights(text);
        if (!written.isEmpty() && !written.contains(nights) && !written.contains(nights + 1)) {
            long first = written.iterator().next();
            out.add(new Hint("stay.checkOutDate", (first == 1 ? "Im Beleg steht 1 Nacht" : "Im Beleg stehen " + first + " Nächte") + ", das sind " + nights));
        }
    }

    private static final Pattern NIGHTS = Pattern.compile("(?iu)(?<![\\d.,])(\\d{1,2})\\s*(?:x\\s*)?(?:nacht|n[äa]chten?|nights?|übernachtung(?:en)?|nuits?|noches|notti)(?!\\p{L})");

    /** Wie viele Nächte der Beleg nennt. */
    static Set<Long> nights(String text) {
        Set<Long> nights = new LinkedHashSet<>();
        Matcher m = NIGHTS.matcher(text == null ? "" : text);
        while (m.find()) {
            nights.add(Long.parseLong(m.group(1)));
        }
        return nights;
    }

    private static void present(List<Hint> out, String field, Object value) {
        if (value == null) {
            out.add(new Hint(field, MISSING));
        }
    }

    /** Ein Tag fehlt, liegt zurück oder trägt im Beleg einen Wochentag, der nicht zu ihm passt. */
    private static void day(List<Hint> out, String field, LocalDate day, LocalDate readOn, BookingFacts facts) {
        if (day == null) {
            out.add(new Hint(field, MISSING));
        } else if (day.isBefore(readOn)) {
            out.add(new Hint(field, "Liegt in der Vergangenheit"));
        } else if (facts.oddWeekdays().contains(day)) {
            out.add(new Hint(field, "Der Wochentag im Beleg passt nicht zu diesem Datum"));
        }
    }

    /** Der Code steht im Beleg, ist aus dem Ortsnamen abgeleitet – oder fehlt. */
    private static void airport(List<Hint> out, String field, String code, String text) {
        if (code == null) {
            out.add(new Hint(field, "Flughafen nicht eindeutig, bitte ergänzen"));
        } else if (!AirportNames.hasCode(text, code)) {
            out.add(new Hint(field, AirportNames.nameIn(text == null ? "" : text, code).isPresent() ? "Aus dem Ortsnamen im Beleg abgeleitet" : NOT_IN_TEXT));
        }
    }

    private static void reference(List<Hint> out, BookingDraft d, String haystack, BookingFacts facts) {
        if (d.reference() == null) {
            out.add(new Hint("reference", "Keine Buchungsnummer gefunden"));
            return;
        }
        String r = squeeze(d.reference());
        if (d.flights().stream().anyMatch(f -> f.number() != null && squeeze(f.number()).equals(r))) {
            out.add(new Hint("reference", "Gleich wie die Flugnummer"));
        } else if (d.journeys().stream().anyMatch(j -> j.number() != null && squeeze(j.number()).equals(r))) {
            out.add(new Hint("reference", "Gleich wie die Zugnummer"));
        } else {
            literal(out, "reference", d.reference(), haystack);
        }
    }

    private static void literal(List<Hint> out, String field, String value, String haystack) {
        if (value != null && !haystack.contains(squeeze(value))) {
            out.add(new Hint(field, NOT_IN_TEXT));
        }
    }

    /** Steht der andere Tag im Beleg, ist nichts angenommen. */
    private static void overnight(List<Hint> out, String field, LocalDate from, LocalTime departure, LocalDate to, LocalTime arrival, BookingFacts facts) {
        if (to != null && from != null && !to.equals(from) && facts.dates().stream().noneMatch(d -> d.value().equals(to))) {
            out.add(new Hint(field, arrival != null && departure != null && arrival.isBefore(departure) ? "Ankunft am nächsten Tag angenommen" : "Anderer Tag als die Abfahrt"));
        }
    }

    private static String squeeze(String s) {
        return BookingEvidence.squeeze(s);
    }

    /** Fehlendes Ankunftsdatum ergänzen, damit es in der Prüfansicht zu sehen ist: derselbe Tag, über Mitternacht der nächste. */
    static BookingDraft withArrivalDates(BookingDraft d) {
        return new BookingDraft(
                d.flights().stream().map(f -> new BookingDraft.Flight(f.number(), f.from(), f.to(), f.departureDate(), f.departureTime(),
                        arrival(f.departureDate(), f.departureTime(), f.arrivalDate(), f.arrivalTime()), f.arrivalTime())).toList(),
                d.stay(), d.totalAmount(), d.totalCurrency(), d.reference(),
                d.journeys().stream().map(j -> new BookingDraft.Journey(j.mode(), j.number(), j.from(), j.to(), j.departureDate(),
                        j.departureTime(), arrival(j.departureDate(), j.departureTime(), j.arrivalDate(), j.arrivalTime()),
                        j.arrivalTime())).toList(),
                d.tickets(), d.car());
    }

    private static LocalDate arrival(LocalDate from, LocalTime departure, LocalDate to, LocalTime arrival) {
        return to != null || from == null || departure == null || arrival == null ? to : arrival.isBefore(departure) ? from.plusDays(1) : from;
    }

    /** Leere Texte werden zu {@code null}, Codes groß; danach muss alles Nötige da sein – sonst {@link IllegalArgumentException}. */
    static BookingDraft requireComplete(BookingDraft d) {
        if (d == null || d.isEmpty()) {
            throw new IllegalArgumentException("Es ist keine Buchung zum Eintragen übrig.");
        }
        if (d.flights().size() > MAX_ENTRIES || d.journeys().size() > MAX_ENTRIES || d.tickets().size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("Das sind zu viele Einträge auf einmal.");
        }
        List<BookingDraft.Flight> flights = new ArrayList<>();
        for (BookingDraft.Flight f : d.flights()) {
            String label = "Flug " + (flights.size() + 1);
            flights.add(new BookingDraft.Flight(text(f.number()), code(f.from(), label + ": Startflughafen"),
                    code(f.to(), label + ": Zielflughafen"), need(f.departureDate(), label + ": Abflugdatum"),
                    need(f.departureTime(), label + ": Abflugzeit"), f.arrivalDate(), need(f.arrivalTime(), label + ": Ankunftszeit")));
        }
        List<BookingDraft.Journey> journeys = new ArrayList<>();
        for (BookingDraft.Journey j : d.journeys()) {
            String label = "Fahrt " + (journeys.size() + 1);
            if (j.mode() == null || !List.of("TRAIN", "FERRY", "BUS").contains(j.mode())) {
                throw new IllegalArgumentException(label + ": Bahn, Fähre oder Bus fehlt.");
            }
            journeys.add(new BookingDraft.Journey(j.mode(), text(j.number()), need(text(j.from()), label + ": Start"),
                    need(text(j.to()), label + ": Ziel"), need(j.departureDate(), label + ": Abfahrtsdatum"),
                    need(j.departureTime(), label + ": Abfahrtszeit"), j.arrivalDate(), need(j.arrivalTime(), label + ": Ankunftszeit")));
        }
        BookingDraft.Stay stay = d.stay();
        if (stay != null) {
            stay = new BookingDraft.Stay(need(text(stay.name()), "Unterkunft: Name"), text(stay.address()),
                    need(stay.checkInDate(), "Unterkunft: Anreise"), stay.checkInTime(),
                    need(stay.checkOutDate(), "Unterkunft: Abreise"), stay.checkOutTime(), text(stay.phone()), text(stay.email()));
            if (!stay.checkOutDate().isAfter(stay.checkInDate())) {
                throw new IllegalArgumentException("Unterkunft: Die Abreise liegt nicht nach der Anreise.");
            }
        }
        List<BookingDraft.Ticket> tickets = new ArrayList<>();
        for (BookingDraft.Ticket t : d.tickets()) {
            String label = "Ticket " + (tickets.size() + 1);
            tickets.add(new BookingDraft.Ticket(need(text(t.title()), label + ": Titel"), text(t.place()),
                    need(t.date(), label + ": Tag"), t.time()));
        }
        BookingDraft.RentalCar car = d.car();
        if (car != null) {
            car = new BookingDraft.RentalCar(text(car.company()), text(car.pickupPlace()), need(car.pickupDate(), "Mietwagen: Abholung"),
                    car.pickupTime(), text(car.returnPlace()), need(car.returnDate(), "Mietwagen: Rückgabe"), car.returnTime());
            if (car.company() == null && car.pickupPlace() == null) {
                throw new IllegalArgumentException("Mietwagen: Anbieter oder Abholort fehlt.");
            }
        }
        return new BookingDraft(flights, stay, d.totalAmount(), text(d.totalCurrency()), text(d.reference()), journeys, tickets, car);
    }

    private static String text(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        if (v.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Eine Angabe ist zu lang (höchstens " + MAX_LENGTH + " Zeichen).");
        }
        return v;
    }

    private static String code(String value, String label) {
        String v = need(text(value), label).toUpperCase(Locale.ROOT);
        if (!v.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException(label + ": Bitte den Code mit drei Buchstaben eintragen, zum Beispiel DUS.");
        }
        return v;
    }

    private static <T> T need(T value, String label) {
        if (value == null) {
            throw new IllegalArgumentException(label + " fehlt.");
        }
        return value;
    }
}
