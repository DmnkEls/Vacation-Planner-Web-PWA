package com.dmnkels.vacationplanner.itinerary.interfaces.rest;

import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Start oder Ziel einer Strecke (#21). Bei Flügen der IATA-Code eines Flughafens (wird vom
 * Verzeichnis aufgelöst, unbekannte Codes bleiben frei erfassbar); sonst Adresse, Bahnhof oder
 * Hafen als Name.
 *
 * @param code     IATA-Code (3 Buchstaben, z. B. HAM); leer bei Adressen, Bahnhöfen, Häfen
 * @param name     Name; leer bei bekanntem Flughafencode (das Verzeichnis liefert ihn)
 * @param city     Stadt; leer bei bekanntem Flughafencode
 * @param latitude Breitengrad; leer bei bekanntem Flughafencode
 * @param longitude Längengrad; leer bei bekanntem Flughafencode
 */
public record RoutePlaceRequest(
        @Size(min = 3, max = 3, message = "Ein Flughafencode hat 3 Buchstaben, z. B. HAM.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Ein Flughafencode hat 3 Buchstaben, z. B. HAM.")
        String code,

        @Size(max = 200, message = "Der Name des Ortes darf höchstens 200 Zeichen lang sein.")
        String name,

        @Size(max = 200, message = "Die Stadt darf höchstens 200 Zeichen lang sein.")
        String city,

        @DecimalMin(value = "-90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        @DecimalMax(value = "90", message = "Der Breitengrad muss zwischen -90 und 90 liegen.")
        BigDecimal latitude,

        @DecimalMin(value = "-180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        @DecimalMax(value = "180", message = "Der Längengrad muss zwischen -180 und 180 liegen.")
        BigDecimal longitude) {

    public RoutePlace toDomain() {
        return new RoutePlace(code, name, city, latitude, longitude, false);
    }
}
