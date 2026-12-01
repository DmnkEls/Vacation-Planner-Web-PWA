package com.dmnkels.vacationplanner.integrations.restaurants;

import java.util.List;

/**
 * Ein Speisebetrieb aus OpenStreetMap, so wie er zwischengespeichert wird: nur das, was die Liste braucht.
 * {@code distanceM} bezieht sich auf den Mittelpunkt des Umkreises (die Unterkunft) und bleibt damit pro Eintrag fest.
 *
 * @param osmId        z. B. {@code node/1234567} – bildet auch den Link zur Karte
 * @param amenity      {@code restaurant}, {@code fast_food} oder {@code cafe}
 * @param cuisines     OSM-Codes, z. B. {@code italian}, {@code pizza}; leer, wenn nicht erfasst
 * @param openingHours opening_hours roh aus OSM; {@code null}, wenn nicht erfasst
 */
public record Place(
        String osmId,
        String name,
        String amenity,
        List<String> cuisines,
        String openingHours,
        double latitude,
        double longitude,
        int distanceM,
        String street,
        String housenumber,
        String city) {

    /** Link zum Eintrag auf openstreetmap.org (stabil, weil an der Objekt-Kennung). */
    public String mapUrl() {
        return "https://www.openstreetmap.org/" + osmId;
    }

    /** Straße und Hausnummer, falls erfasst; sonst {@code null}. */
    public String addressLine() {
        if (street == null || street.isBlank()) {
            return null;
        }
        return housenumber == null || housenumber.isBlank() ? street : street + " " + housenumber;
    }
}
