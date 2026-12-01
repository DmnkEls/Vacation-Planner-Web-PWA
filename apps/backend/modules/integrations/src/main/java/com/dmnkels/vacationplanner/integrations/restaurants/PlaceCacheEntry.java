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

    public static String key(double lat, double lon, int radiusM) {
        return String.format(Locale.ROOT, "r%d:%.4f:%.4f", radiusM, lat, lon);
    }

    public static PlaceCacheEntry of(double lat, double lon, int radiusM, String zoneId, Instant fetchedAt, List<Place> places) {
        return new PlaceCacheEntry(key(lat, lon, radiusM), lat, lon, radiusM, zoneId, fetchedAt, places);
    }
}
