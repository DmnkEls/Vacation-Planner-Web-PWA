package com.dmnkels.vacationplanner.accommodation.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Ein Tag im Hafenplan einer Kreuzfahrt: der Hafen, in dem das Schiff liegt, mit Liegezeit – oder ein
 * Seetag ({@code placeName} leer). An diesen Tagen gilt der Hafen als Ort für Wetter, Ideen und Restaurants,
 * nicht der Ort der Unterkunft.
 *
 * @param arrivalTime   Ankunft im Hafen; leer, wenn das Schiff dort schon liegt (z. B. am Einschiffungstag)
 * @param departureTime Abfahrt aus dem Hafen; leer, wenn man dort von Bord geht
 */
public record PortCall(
        LocalDate date,
        String placeName,
        BigDecimal latitude,
        BigDecimal longitude,
        LocalTime arrivalTime,
        LocalTime departureTime) {

    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MAX_LNG = new BigDecimal("180");

    public PortCall {
        if (date == null) {
            throw new IllegalArgumentException("Jeder Tag im Hafenplan braucht ein Datum.");
        }
        placeName = StayDetails.blankToNull(placeName);
        if (placeName == null) {
            // Seetag: kein Hafen, keine Koordinaten, keine Liegezeit
            latitude = null;
            longitude = null;
            arrivalTime = null;
            departureTime = null;
        }
        if ((latitude == null) != (longitude == null)) {
            throw new IllegalArgumentException("Breiten- und Längengrad des Hafens gehören zusammen.");
        }
        if (latitude != null && (latitude.abs().compareTo(MAX_LAT) > 0 || longitude.abs().compareTo(MAX_LNG) > 0)) {
            throw new IllegalArgumentException("Die Koordinaten des Hafens liegen außerhalb des gültigen Bereichs.");
        }
        if (arrivalTime != null && departureTime != null && !departureTime.isAfter(arrivalTime)) {
            throw new IllegalArgumentException("Am " + date + " muss die Abfahrt nach der Ankunft liegen.");
        }
    }

    public boolean isSeaDay() {
        return placeName == null;
    }
}
