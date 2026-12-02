package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Unterkunfts-Option beim Anlegen und Ersetzen (ersetzt alle Details).
 *
 * @param amount       Preis in {@code currency}; leer, wenn noch unbekannt
 * @param priceUnit    {@code TOTAL} (Vorgabe) oder {@code PER_NIGHT}
 * @param nights       Nächte des Aufenthalts; leer, wenn noch offen
 * @param currency     ISO-4217-Code; leer = Reiserwährung
 * @param exchangeRate 1 {@code currency} = ? Reiserwährung; Pflicht bei Fremdwährung
 */
public record AccommodationOptionRequest(
        @NotBlank(message = "Der Name der Unterkunft fehlt.")
        @Size(max = 200, message = "Der Name darf höchstens 200 Zeichen lang sein.")
        String name,

        @Size(max = 200, message = "Der Ort darf höchstens 200 Zeichen lang sein.")
        String placeName,

        @DecimalMin(value = "-90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        @DecimalMax(value = "90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        BigDecimal latitude,

        @DecimalMin(value = "-180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        @DecimalMax(value = "180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        BigDecimal longitude,

        @Size(max = 2000, message = "Der Link darf höchstens 2000 Zeichen lang sein.")
        @Pattern(regexp = "(?i)^https?://\\S+$", message = "Der Link muss mit http:// oder https:// beginnen.")
        String link,

        @DecimalMin(value = "0", inclusive = false, message = "Der Preis muss größer als 0 sein.")
        @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.")
        BigDecimal amount,

        PriceUnit priceUnit,

        @Min(value = 1, message = "Die Anzahl der Nächte muss zwischen 1 und 365 liegen.")
        @Max(value = 365, message = "Die Anzahl der Nächte muss zwischen 1 und 365 liegen.")
        Integer nights,

        @Size(min = 3, max = 3, message = "Währung als ISO-4217-Code, z. B. EUR.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Währung als ISO-4217-Code, z. B. EUR.")
        String currency,

        @DecimalMin(value = "0", inclusive = false, message = "Der Kurs muss größer als 0 sein.")
        BigDecimal exchangeRate,

        LocalDate freeCancellationUntil,

        @Size(max = 1000, message = "Die Stornierbedingungen dürfen höchstens 1000 Zeichen lang sein.")
        String cancellationTerms,

        Board board,

        @Size(max = 2000, message = "Die Notizen dürfen höchstens 2000 Zeichen lang sein.")
        String notes,

        @Valid
        StayDetailsRequest stay) {
}
