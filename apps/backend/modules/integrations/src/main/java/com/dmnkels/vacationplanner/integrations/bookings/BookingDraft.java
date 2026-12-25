package com.dmnkels.vacationplanner.integrations.bookings;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Was aus einer Bestätigung erkannt wurde (#114) – nur Werte, die im Text belegt sind. Was fehlt, ist {@code null}: Die
 * Prüfansicht zeigt die Lücke, eintragen lässt sich der Entwurf erst vollständig. Wird bis zur Zuordnung zu einer Reise als
 * JSON gespeichert; ältere Entwürfe ohne Bahn, Tickets und Mietwagen lesen sich mit leeren Listen.
 */
public record BookingDraft(List<Flight> flights, Stay stay, BigDecimal totalAmount, String totalCurrency,
                           String reference, List<Journey> journeys, List<Ticket> tickets, RentalCar car) {

    @JsonCreator
    public BookingDraft {
        flights = flights == null ? List.of() : List.copyOf(flights);
        journeys = journeys == null ? List.of() : List.copyOf(journeys);
        tickets = tickets == null ? List.of() : List.copyOf(tickets);
    }

    /** Flug und/oder Unterkunft (Etappe 1). */
    public BookingDraft(List<Flight> flights, Stay stay, BigDecimal totalAmount, String totalCurrency, String reference) {
        this(flights, stay, totalAmount, totalCurrency, reference, List.of(), List.of(), null);
    }

    public record Flight(String number, String from, String to, LocalDate departureDate, LocalTime departureTime,
                         LocalDate arrivalDate, LocalTime arrivalTime) {
    }

    public record Stay(String name, String address, LocalDate checkInDate, LocalTime checkInTime, LocalDate checkOutDate,
                       LocalTime checkOutTime, String phone, String email) {
    }

    /**
     * Bahn, Fähre oder Fernbus (Etappe 2). {@code mode}: TRAIN, FERRY oder BUS. Bahnhöfe und Häfen stehen wörtlich
     * im Text; die Zugnummer (z. B. ICE 578) stammt aus den Regeln.
     */
    public record Journey(String mode, String number, String from, String to, LocalDate departureDate,
                          LocalTime departureTime, LocalDate arrivalDate, LocalTime arrivalTime) {
    }

    /** Ticket für Eintritt, Führung oder Ausflug (Etappe 3): Titel und Ort wörtlich, Tag und Uhrzeit aus den Regeln. */
    public record Ticket(String title, String place, LocalDate date, LocalTime time) {
    }

    /** Mietwagen (Etappe 3): Anbieter und Stationen wörtlich, Abholung und Rückgabe aus den Regeln. */
    public record RentalCar(String company, String pickupPlace, LocalDate pickupDate, LocalTime pickupTime,
                            String returnPlace, LocalDate returnDate, LocalTime returnTime) {
    }

    /** Kein Flug landet vor dem Tag seines Abflugs oder mehr als zwei Tage danach (Los Angeles – Auckland). */
    static boolean plausibleArrival(LocalDate departure, LocalDate arrival) {
        return departure != null && arrival != null && !arrival.isBefore(departure) && !arrival.isAfter(departure.plusDays(2));
    }

    /**
     * Flüge ordnen (#114): Ein Ankunftsdatum, das nicht zum Abflug passt, fällt weg; der Import rechnet es dann aus den
     * Uhrzeiten (am selben Tag, über Mitternacht am nächsten). Sind es Hin- und Rückflug und der „Rückflug“ startet vor dem
     * Hinflug, stehen beide in der richtigen Reihenfolge.
     */
    public BookingDraft settledFlights() {
        List<Flight> settled = new ArrayList<>();
        for (Flight f : flights) {
            settled.add(new Flight(f.number(), f.from(), f.to(), f.departureDate(), f.departureTime(),
                    plausibleArrival(f.departureDate(), f.arrivalDate()) ? f.arrivalDate() : null, f.arrivalTime()));
        }
        if (settled.size() == 2) {
            Flight first = settled.get(0);
            Flight second = settled.get(1);
            boolean back = first.from() != null && first.to() != null && first.from().equals(second.to()) && first.to().equals(second.from());
            if (back && first.departureDate() != null && second.departureDate() != null && second.departureDate().isBefore(first.departureDate())) {
                settled = List.of(second, first);
            }
        }
        return new BookingDraft(settled, stay, totalAmount, totalCurrency, reference, journeys, tickets, car);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return flights.isEmpty() && stay == null && journeys.isEmpty() && tickets.isEmpty() && car == null;
    }

    private List<LocalDate[]> spans() {
        List<LocalDate[]> spans = new ArrayList<>();
        if (stay != null) {
            spans.add(new LocalDate[]{stay.checkInDate(), stay.checkOutDate()});
        }
        for (Flight f : flights) {
            spans.add(new LocalDate[]{f.departureDate(), f.arrivalDate() == null ? f.departureDate() : f.arrivalDate()});
        }
        for (Journey j : journeys) {
            spans.add(new LocalDate[]{j.departureDate(), j.arrivalDate() == null ? j.departureDate() : j.arrivalDate()});
        }
        for (Ticket t : tickets) {
            spans.add(new LocalDate[]{t.date(), t.date()});
        }
        if (car != null) {
            spans.add(new LocalDate[]{car.pickupDate(), car.returnDate()});
        }
        return spans;
    }

    /** Frühester Tag der Buchung – für die Suche nach der passenden Reise. */
    public LocalDate firstDay() {
        LocalDate first = null;
        for (LocalDate[] s : spans()) {
            if (s[0] != null && (first == null || s[0].isBefore(first))) {
                first = s[0];
            }
        }
        return first;
    }

    /** Nach dem ersten Tag und höchstens 30 Tage nach dem letzten, und an dem Tag beginnt oder endet kein Eintrag. */
    boolean leavesOpen(LocalDate day) {
        LocalDate first = firstDay();
        return first != null && day.isAfter(first) && !day.isAfter(lastDay().plusDays(30))
                && spans().stream().noneMatch(s -> day.equals(s[0]) || day.equals(s[1]));
    }

    /** Letzter Tag der Buchung. */
    public LocalDate lastDay() {
        LocalDate last = null;
        for (LocalDate[] s : spans()) {
            LocalDate end = s[1] == null ? s[0] : s[1];
            if (end != null && (last == null || end.isAfter(last))) {
                last = end;
            }
        }
        return last;
    }
}
