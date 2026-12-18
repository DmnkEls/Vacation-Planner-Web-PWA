package com.dmnkels.vacationplanner.activities.interfaces.rest;

import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import com.dmnkels.vacationplanner.activities.domain.BookingStatus;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Aktivität beim Anlegen und Ersetzen (ersetzt alle Details).
 *
 * @param date         Reisetag; muss im Reisezeitraum liegen (sonst 422)
 * @param startTime    leer = Idee ohne feste Uhrzeit
 * @param amount       Kosten in {@code currency}; leer, wenn nichts anfällt
 * @param currency     ISO-4217-Code; leer = Reiserwährung
 * @param exchangeRate 1 {@code currency} = ? Reiserwährung; Pflicht bei Fremdwährung
 */
public record ActivityRequest(
        @NotNull(message = "Das Datum der Aktivität fehlt.")
        LocalDate date,
        LocalTime startTime,
        @NotBlank(message = "Der Titel der Aktivität fehlt.")
        @Size(max = 200, message = "Der Titel darf höchstens 200 Zeichen lang sein.")
        String title,
        ActivityCategory category,
        @Size(max = 200, message = "Der Ort darf höchstens 200 Zeichen lang sein.")
        String placeName,
        @DecimalMin(value = "-90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        @DecimalMax(value = "90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        BigDecimal latitude,
        @DecimalMin(value = "-180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        @DecimalMax(value = "180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        BigDecimal longitude,
        @DecimalMin(value = "0", inclusive = false, message = "Die Kosten müssen größer als 0 sein.")
        @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.")
        BigDecimal amount,
        @Size(min = 3, max = 3, message = "Währung als ISO-4217-Code, z. B. EUR.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Währung als ISO-4217-Code, z. B. EUR.")
        String currency,
        @DecimalMin(value = "0", inclusive = false, message = "Der Kurs muss größer als 0 sein.")
        BigDecimal exchangeRate,
        BookingStatus bookingStatus,
        @Size(max = 2000, message = "Der Link darf höchstens 2000 Zeichen lang sein.")
        @Pattern(regexp = "(?i)^https?://\\S+$", message = "Der Link muss mit http:// oder https:// beginnen.")
        String link,
        @Size(max = 2000, message = "Die Notizen dürfen höchstens 2000 Zeichen lang sein.")
        String notes,
        /** Nur bei Kategorie TOUR: Endpunkt und Stops; sonst wird eine vorhandene Tour entfernt. */
        TourBody tour) {
}
