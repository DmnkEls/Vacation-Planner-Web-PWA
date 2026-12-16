package com.dmnkels.vacationplanner.itinerary.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Eine Strecke einer Reise (#21): Anreise, Abreise oder der Weg von A nach B unterwegs – mit
 * Auto, Zug, Flugzeug, Schiff oder sonst wie. Start und Ziel sind {@link RoutePlace}; bei Flügen
 * sind das Flughäfen mit IATA-Code, die die Anwendung über das {@link AirportDirectory} auflöst.
 *
 * <p>Die Ankunft darf nie vor der Abfahrt liegen. Liegen Abfahrt und Ankunft an verschiedenen
 * Kalendertagen – je Ortszeit am Ort –, gehört die Strecke zu beiden Tagen ({@link #isOn}).
 */
public record Route(
        UUID id,
        UUID tripId,
        TravelMode mode,
        RoutePlace from,
        RoutePlace to,
        OffsetDateTime departureAt,
        OffsetDateTime arrivalAt,
        String number,
        String bookingReference,
        String seat,
        String luggage,
        RouteCost cost,
        String link,
        String notes,
        Instant createdAt,
        CarKind carKind) {

    /** Strecke ohne Art (Flug, Zug, Fähre oder Strecken vor der Auswahl „Mietwagen oder eigenes Auto“). */
    public Route(UUID id, UUID tripId, TravelMode mode, RoutePlace from, RoutePlace to, OffsetDateTime departureAt,
                 OffsetDateTime arrivalAt, String number, String bookingReference, String seat, String luggage,
                 RouteCost cost, String link, String notes, Instant createdAt) {
        this(id, tripId, mode, from, to, departureAt, arrivalAt, number, bookingReference, seat, luggage, cost, link,
                notes, createdAt, null);
    }

    public Route {
        if (mode == null) {
            throw new IllegalArgumentException("Die Verkehrsart der Strecke fehlt.");
        }
        if (from == null) {
            throw new IllegalArgumentException("Der Start der Strecke fehlt.");
        }
        if (to == null) {
            throw new IllegalArgumentException("Das Ziel der Strecke fehlt.");
        }
        if (departureAt == null || arrivalAt == null) {
            throw new IllegalArgumentException("Abfahrt und Ankunft gehören zur Strecke – trag beide Zeiten ein.");
        }
        if (arrivalAt.isBefore(departureAt)) {
            throw new IllegalArgumentException("Die Ankunft liegt vor der Abfahrt – bitte die Zeiten prüfen.");
        }
        if (mode.usesAirportCodes()) {
            if (from.code() == null || to.code() == null) {
                throw new IllegalArgumentException(
                        "Bei einem Flug brauchen Abflug und Ankunft einen Flughafencode (3 Buchstaben), z. B. HAM.");
            }
            if (from.code().equals(to.code())) {
                throw new IllegalArgumentException("Abflug und Ankunft sind derselbe Flughafen – bitte das Ziel prüfen.");
            }
        } else if (!from.isNamed() || !to.isNamed()) {
            throw new IllegalArgumentException("Start und Ziel brauchen einen Namen – Adresse, Bahnhof oder Hafen.");
        }
        number = blankToNull(number);
        bookingReference = blankToNull(bookingReference);
        seat = blankToNull(seat);
        luggage = blankToNull(luggage);
        link = blankToNull(link);
        notes = blankToNull(notes);
        if (mode != TravelMode.CAR) {
            carKind = null;
        }
    }

    /** Ersetzt alle Details; id, tripId und Anlegezeitpunkt bleiben. */
    public Route withDetails(TravelMode newMode, RoutePlace newFrom, RoutePlace newTo, OffsetDateTime departure,
                             OffsetDateTime arrival, String newNumber, String newBookingReference, String newSeat,
                             String newLuggage, RouteCost newCost, String newLink, String newNotes, CarKind newCarKind) {
        return new Route(id, tripId, newMode, newFrom, newTo, departure, arrival, newNumber, newBookingReference,
                newSeat, newLuggage, newCost, newLink, newNotes, createdAt, newCarKind);
    }

    /** Der Tag der Abfahrt am Abfahrtsort – die Ortszeit der Abfahrt. */
    public LocalDate departureDay() {
        return departureAt.toLocalDate();
    }

    /**
     * Der Tag der Ankunft am Ankunftsort – die Ortszeit der Ankunft. Über die Datumsgrenze liegt er
     * vor dem Abfahrtstag.
     */
    public LocalDate arrivalDay() {
        return arrivalAt.toLocalDate();
    }

    /**
     * Wahr, wenn an diesem Tag abgefahren, angekommen oder unterwegs ist – je Kalendertag am Ort, für den
     * Tagesplan (#23). Liegt der Ankunftstag vor dem Abfahrtstag (über die Datumsgrenze), zählen beide.
     */
    public boolean isOn(LocalDate day) {
        LocalDate first = departureDay().isBefore(arrivalDay()) ? departureDay() : arrivalDay();
        LocalDate last = departureDay().isBefore(arrivalDay()) ? arrivalDay() : departureDay();
        return !day.isBefore(first) && !day.isAfter(last);
    }

    public Duration duration() {
        return Duration.between(departureAt.toInstant(), arrivalAt.toInstant());
    }

    /** Startet und endet an verschiedenen Kalendertagen – je Ortszeit am Ort. */
    public boolean spansDays() {
        return !departureDay().equals(arrivalDay());
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
