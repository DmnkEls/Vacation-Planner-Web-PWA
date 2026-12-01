package com.dmnkels.vacationplanner.itinerary.domain;

import java.math.BigDecimal;

/**
 * Ein Flughafen aus dem Verzeichnis (OurAirports, gemeinfrei – ADR-0015): über den IATA-Code
 * erkannt, mit Name, Stadt und Koordinaten.
 */
public record Airport(
        String iata,
        String name,
        String city,
        String country,
        BigDecimal latitude,
        BigDecimal longitude) {

    /** Der Flughafen als Ort einer Strecke. */
    public RoutePlace toPlace() {
        return new RoutePlace(iata, name, city, latitude, longitude, true);
    }
}
