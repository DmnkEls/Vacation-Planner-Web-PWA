package com.dmnkels.vacationplanner.integrations.restaurants;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Zwischengespeichertes Ergebnis eines Umkreises (#24): Koordinaten, Umkreis, Ortszeitzone, Abrufzeitpunkt und die
 * Trefferliste. Der Schlüssel rundet die Koordinaten (~11 m), damit Unterkünfte in demselben Haus denselben Eintrag
 * teilen – dieselbe Anfrage am selben Tag löst so keine zweite Dienst_abfrage aus.
 */
public record PlaceCacheEntry(
        String key,
        double latitude,
        double longitude,
        int radiusM,
        String zoneId,
        Instant fetchedAt,
        List<Place> places) {

    /** Schlüssel für Speisebetriebe (#24). */
    public static String key(double lat, double lon, int radiusM) {
        return String.format(Locale.ROOT, "r%d:%.4f:%.4f", radiusM, lat, lon);
    }

    /** Schlüssel für Orte für Aktivitäten (#109) – eigener Präfix, damit sich beide Listen nicht überschreiben. */
    /** Schlüssel für Supermärkte und Läden (#219), eigener Präfix damit er nicht mit Restaurants kollidiert. */
    public static String shopsKey(double lat, double lon, int radiusM) {
        return "m" + key(lat, lon, radiusM).substring(1);
    }

    public static String sightsKey(double lat, double lon, int radiusM) {
        return "s" + key(lat, lon, radiusM).substring(1);
    }

    public static PlaceCacheEntry of(double lat, double lon, int radiusM, String zoneId, Instant fetchedAt, List<Place> places) {
        return new PlaceCacheEntry(key(lat, lon, radiusM), lat, lon, radiusM, zoneId, fetchedAt, places);
    }

    public static PlaceCacheEntry of(String key, double lat, double lon, int radiusM, String zoneId, Instant fetchedAt, List<Place> places) {
        return new PlaceCacheEntry(key, lat, lon, radiusM, zoneId, fetchedAt, places);
    }
}
