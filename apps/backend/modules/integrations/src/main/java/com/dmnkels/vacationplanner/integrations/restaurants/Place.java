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
 * @param category     bei Orten im Umkreis (#109) der Code aus {@link Sights}, z. B. {@code museum}; bei Speisebetrieben {@code null}
 * @param wikidata     Wikidata-Kennung (z. B. {@code Q1234}), falls in OSM erfasst – Grundlage für „Bekannte zuerst“
 * @param website      Website aus OSM ({@code website}/{@code contact:website}), für spätere Speisekarten (#116)
 * @param wheelchair   {@code yes}, {@code limited} oder {@code no} aus OSM; {@code null}, wenn nicht erfasst
 * @param free         {@code true} bei {@code fee=no}, {@code false} bei {@code fee=yes}, sonst {@code null}
 * @param diets        {@code vegetarian}/{@code vegan}, wenn OSM {@code diet:*=yes|only} führt
 * @param languages    in wie vielen Wikipedia-Sprachen es einen Artikel gibt (über Wikidata, #109); {@code null} = unbekannt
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
        String city,
        String category,
        String wikidata,
        String website,
        String wheelchair,
        Boolean free,
        List<String> diets,
        Integer languages,
        String readableName) {

    /** Dieselbe Stelle mit bekannter Zahl der Wikipedia-Sprachen. */
    public Place withLanguages(Integer count) {
        return new Place(osmId, name, amenity, cuisines, openingHours, latitude, longitude, distanceM, street, housenumber,
                city, category, wikidata, website, wheelchair, free, diets, count, readableName);
    }

    public Place {
        diets = diets == null ? List.of() : List.copyOf(diets);
    }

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
