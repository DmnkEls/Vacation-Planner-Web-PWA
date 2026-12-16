package com.dmnkels.vacationplanner.itinerary.interfaces.rest;

import com.dmnkels.vacationplanner.itinerary.domain.CarKind;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Eine Strecke beim Anlegen und Ersetzen (ersetzt alle Details).
 *
 * @param departureAt   Abfahrt mit Zone-Offset, z. B. {@code 2027-06-14T09:30:00+02:00}
 * @param arrivalAt     Ankunft mit Zone-Offset; darf nicht vor der Abfahrt liegen (422)
 * @param number        Flug-, Zug- oder Fährnummer
 * @param luggage       Gepäck, z. B. „1 Handgepäck, 1 Koffer 23 kg“
 * @param amount        Kosten in {@code currency}; leer, wenn nichts erfasst
 * @param currency      ISO-4217-Code; leer = Reiserwährung
 * @param exchangeRate  1 {@code currency} = ? Reiserwährung; Pflicht bei Fremdwährung
 */
public record RouteRequest(
        @NotNull(message = "Die Verkehrsart fehlt.")
        TravelMode mode,

        @NotNull(message = "Der Start der Strecke fehlt.")
        @Valid
        RoutePlaceRequest from,

        @NotNull(message = "Das Ziel der Strecke fehlt.")
        @Valid
        RoutePlaceRequest to,

        @NotNull(message = "Abfahrt und Ankunft gehören zur Strecke – trag beide Zeiten ein.")
        OffsetDateTime departureAt,

        @NotNull(message = "Abfahrt und Ankunft gehören zur Strecke – trag beide Zeiten ein.")
        OffsetDateTime arrivalAt,

        @Size(max = 50, message = "Die Nummer darf höchstens 50 Zeichen lang sein.")
        String number,

        @Size(max = 100, message = "Die Buchungsreferenz darf höchstens 100 Zeichen lang sein.")
        String bookingReference,

        /** Nur bei Verkehrsart Auto: Mietwagen oder eigenes Auto. */
        CarKind carKind,

        @Size(max = 50, message = "Der Sitz darf höchstens 50 Zeichen lang sein.")
        String seat,

        @Size(max = 200, message = "Das Gepäck darf höchstens 200 Zeichen lang sein.")
        String luggage,

        @DecimalMin(value = "0", inclusive = false, message = "Die Kosten müssen größer als 0 sein.")
        @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.")
        BigDecimal amount,

        @Size(min = 3, max = 3, message = "Währung als ISO-4217-Code, z. B. EUR.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Währung als ISO-4217-Code, z. B. EUR.")
        String currency,

        @DecimalMin(value = "0", inclusive = false, message = "Der Kurs muss größer als 0 sein.")
        BigDecimal exchangeRate,

        @Size(max = 2000, message = "Der Link darf höchstens 2000 Zeichen lang sein.")
        @Pattern(regexp = "(?i)^https?://\\S+$", message = "Der Link muss mit http:// oder https:// beginnen.")
        String link,

        @Size(max = 2000, message = "Die Notizen dürfen höchstens 2000 Zeichen lang sein.")
        String notes) {
}
