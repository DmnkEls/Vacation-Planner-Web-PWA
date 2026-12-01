package com.dmnkels.vacationplanner.itinerary.domain;

/** Wie eine Strecke zurückgelegt wird (#21). */
public enum TravelMode {
    CAR("Auto"),
    TRAIN("Zug"),
    FLIGHT("Flugzeug"),
    FERRY("Schiff"),
    OTHER("Sonstiges");

    private final String label;

    TravelMode(String label) {
        this.label = label;
    }

    /** Deutsche Bezeichnung für Meldungen und Oberfläche. */
    public String label() {
        return label;
    }

    /** Flüge starten und landen an Flughäfen – Ort mit IATA-Code. */
    public boolean usesAirportCodes() {
        return this == FLIGHT;
    }
}
