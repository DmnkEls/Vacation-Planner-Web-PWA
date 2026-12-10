package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.PortCall;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Ein Tag im Hafenplan einer Kreuzfahrt. Ohne {@code placeName} ist es ein Seetag.
 *
 * @param arrivalTime   Ankunft als HH:mm; leer, wenn das Schiff schon im Hafen liegt
 * @param departureTime Abfahrt als HH:mm; leer, wenn man dort von Bord geht
 */
public record PortCallRequest(
        @NotNull(message = "Jeder Tag im Hafenplan braucht ein Datum.")
        LocalDate date,

        @Size(max = 200, message = "Der Hafen darf höchstens 200 Zeichen lang sein.")
        String placeName,

        @DecimalMin(value = "-90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        @DecimalMax(value = "90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        BigDecimal latitude,

        @DecimalMin(value = "-180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        @DecimalMax(value = "180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        BigDecimal longitude,

        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$",
                message = "Die Ankunft im Format HH:mm angeben, z. B. 08:00.")
        String arrivalTime,

        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$",
                message = "Die Abfahrt im Format HH:mm angeben, z. B. 17:00.")
        String departureTime) {

    public PortCall toDomain() {
        return new PortCall(date, placeName, latitude, longitude, parseTime(arrivalTime), parseTime(departureTime));
    }

    private static LocalTime parseTime(String time) {
        return time == null || time.isBlank() ? null : LocalTime.parse(time);
    }
}
