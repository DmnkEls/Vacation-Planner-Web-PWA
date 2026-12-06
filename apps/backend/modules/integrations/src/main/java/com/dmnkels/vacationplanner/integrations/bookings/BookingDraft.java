package com.dmnkels.vacationplanner.integrations.bookings;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Was aus einer Bestätigung erkannt wurde (#114) – nur Werte, die die Regeln im Text gefunden haben, und Namen,
 * die wörtlich im Text stehen. Wird bis zur Zuordnung zu einer Reise als JSON gespeichert.
 */
public record BookingDraft(List<Flight> flights, Stay stay, BigDecimal totalAmount, String totalCurrency,
                           String reference) {

    public BookingDraft {
        flights = flights == null ? List.of() : List.copyOf(flights);
    }

    public record Flight(String number, String from, String to, LocalDate departureDate, LocalTime departureTime,
                         LocalDate arrivalDate, LocalTime arrivalTime) {
    }

    public record Stay(String name, String address, LocalDate checkInDate, LocalTime checkInTime, LocalDate checkOutDate,
                       LocalTime checkOutTime, String phone, String email) {
    }

    public boolean isEmpty() {
        return flights.isEmpty() && stay == null;
    }

    /** Frühester Tag der Buchung – für die Suche nach der passenden Reise. */
    public LocalDate firstDay() {
        LocalDate first = stay == null ? null : stay.checkInDate();
        for (Flight f : flights) {
            if (first == null || f.departureDate().isBefore(first)) {
                first = f.departureDate();
            }
        }
        return first;
    }

    /** Letzter Tag der Buchung. */
    public LocalDate lastDay() {
        LocalDate last = stay == null ? null : stay.checkOutDate();
        for (Flight f : flights) {
            LocalDate d = f.arrivalDate() == null ? f.departureDate() : f.arrivalDate();
            if (last == null || d.isAfter(last)) {
                last = d;
            }
        }
        return last;
    }
}
