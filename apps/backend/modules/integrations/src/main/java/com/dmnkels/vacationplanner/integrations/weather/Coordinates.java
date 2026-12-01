package com.dmnkels.vacationplanner.integrations.weather;

/** Gemeinsame Prüfung der Koordinaten für alle Wetter-Aufrufe (aktuell, Tagesvorhersage, Klima). */
final class Coordinates {

    private Coordinates() {
    }

    /** Wirft {@link IllegalArgumentException}, wenn Breite oder Länge außerhalb des gültigen Bereichs liegen. */
    static void check(double lat, double lon) {
        if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new IllegalArgumentException("Ungültige Koordinaten (lat -90..90, lon -180..180).");
        }
    }

    /** ~1 km Raster reicht für Wetter und lässt Anfragen aus der Nähe denselben Cache-Eintrag teilen. */
    static String cacheKey(double lat, double lon) {
        return String.format(java.util.Locale.ROOT, "%.2f,%.2f", lat, lon);
    }
}
