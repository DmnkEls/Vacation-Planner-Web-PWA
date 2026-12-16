package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.itinerary.domain.CarKind;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Eine Strecke, wie sie angelegt oder ersetzt wird (#21). Flughäfen sind über den IATA-Code
 * erkannt, sobald der Service das Verzeichnis fragt; hier stehen noch die Angaben des Nutzers.
 *
 * @param amount       Kosten in {@code currency}; leer, wenn nichts erfasst
 * @param currency     ISO-4217-Code; leer = Reiserwährung
 * @param exchangeRate 1 {@code currency} = ? Reiserwährung; Pflicht bei Fremdwährung
 */
public record RouteInput(
        TravelMode mode,
        RoutePlace from,
        RoutePlace to,
        OffsetDateTime departureAt,
        OffsetDateTime arrivalAt,
        String number,
        String bookingReference,
        String seat,
        String luggage,
        BigDecimal amount,
        String currency,
        BigDecimal exchangeRate,
        String link,
        String notes,
        CarKind carKind) {

    /** Ohne Art der Autostrecke (Flug, Zug, Fähre). */
    public RouteInput(TravelMode mode, RoutePlace from, RoutePlace to, OffsetDateTime departureAt,
                      OffsetDateTime arrivalAt, String number, String bookingReference, String seat, String luggage,
                      BigDecimal amount, String currency, BigDecimal exchangeRate, String link, String notes) {
        this(mode, from, to, departureAt, arrivalAt, number, bookingReference, seat, luggage, amount, currency,
                exchangeRate, link, notes, null);
    }

    public RouteInput {
        number = blankToNull(number);
        bookingReference = blankToNull(bookingReference);
        seat = blankToNull(seat);
        luggage = blankToNull(luggage);
        link = blankToNull(link);
        notes = blankToNull(notes);
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
