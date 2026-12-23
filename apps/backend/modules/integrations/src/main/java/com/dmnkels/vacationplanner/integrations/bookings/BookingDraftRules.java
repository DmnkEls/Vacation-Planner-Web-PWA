package com.dmnkels.vacationplanner.integrations.bookings;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private static final Pattern CHANGED = Pattern.compile("(?i)storniert|umgebucht|entfällt|annulliert|cancelled|canceled|rebooked");

    private BookingDraftRules() {
    }

    static List<Hint> hints(BookingDraft d, String text, LocalDate readOn) {
        List<Hint> out = new ArrayList<>();
        String haystack = squeeze(text);
        if (text != null && text.length() > BookingReader.MAX_TEXT) {
            out.add(new Hint("", "Der Beleg ist lang, das Ende wurde nur zum Teil ausgewertet. Bitte prüfen, ob eine Buchung fehlt."));
        }
        if (text != null && CHANGED.matcher(text).find()) {
            out.add(new Hint("", "Im Beleg steht etwas von einer Änderung oder Stornierung."));
        }
        for (int i = 0; i < d.flights().size(); i++) {
            BookingDraft.Flight f = d.flights().get(i);
            String p = "flights." + i + ".";
            if (f.number() == null) {
                out.add(new Hint(p + "number", "Keine Flugnummer gefunden"));
            } else {
                literal(out, p + "number", f.number(), haystack);
            }
            literal(out, p + "from", f.from(), haystack);
            literal(out, p + "to", f.to(), haystack);
            past(out, p + "departureDate", f.departureDate(), readOn);
            overnight(out, p + "arrivalDate", f.departureDate(), f.departureTime(), f.arrivalDate(), f.arrivalTime());
            for (int k = 0; k < i; k++) {
                BookingDraft.Flight other = d.flights().get(k);
                if (f.number() != null && f.number().equals(other.number())) {
                    out.add(new Hint(p + "number", "Gleiche Flugnummer wie Flug " + (k + 1)));
                    break;
                }
                if (f.departureDate().equals(other.departureDate()) && f.departureTime().equals(other.departureTime())) {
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
            past(out, p + "departureDate", j.departureDate(), readOn);
            overnight(out, p + "arrivalDate", j.departureDate(), j.departureTime(), j.arrivalDate(), j.arrivalTime());
        }
        if (d.stay() != null) {
            literal(out, "stay.name", d.stay().name(), haystack);
            literal(out, "stay.address", d.stay().address(), haystack);
            past(out, "stay.checkInDate", d.stay().checkInDate(), readOn);
            if (d.stay().checkOutDate().isAfter(d.stay().checkInDate().plusDays(40))) {
                out.add(new Hint("stay.checkOutDate", "Mehr als 40 Nächte"));
            }
        }
        for (int i = 0; i < d.tickets().size(); i++) {
            BookingDraft.Ticket t = d.tickets().get(i);
            literal(out, "tickets." + i + ".title", t.title(), haystack);
            literal(out, "tickets." + i + ".place", t.place(), haystack);
            past(out, "tickets." + i + ".date", t.date(), readOn);
        }
        if (d.car() != null) {
            past(out, "car.pickupDate", d.car().pickupDate(), readOn);
            if (d.car().pickupTime() == null) {
                out.add(new Hint("car.pickupTime", "Uhrzeit fehlt, sonst gilt 10:00"));
            }
            if (d.car().returnTime() == null) {
                out.add(new Hint("car.returnTime", "Uhrzeit fehlt, sonst gilt 10:00"));
            }
        }
        reference(out, d, haystack);
        return out;
    }

    private static void reference(List<Hint> out, BookingDraft d, String haystack) {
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

    private static void past(List<Hint> out, String field, LocalDate day, LocalDate readOn) {
        if (day.isBefore(readOn)) {
            out.add(new Hint(field, "Liegt in der Vergangenheit"));
        }
    }

    private static void overnight(List<Hint> out, String field, LocalDate from, LocalTime departure, LocalDate to, LocalTime arrival) {
        if (to != null && !to.equals(from)) {
            out.add(new Hint(field, arrival.isBefore(departure) ? "Ankunft am nächsten Tag angenommen" : "Anderer Tag als die Abfahrt"));
        }
    }

    private static String squeeze(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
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
        return to != null ? to : arrival.isBefore(departure) ? from.plusDays(1) : from;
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
