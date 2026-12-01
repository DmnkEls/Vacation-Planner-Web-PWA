package com.dmnkels.vacationplanner.itinerary.domain;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Ein Ort an einer Strecke (#21): Start oder Ziel – Adresse, Bahnhof, Hafen oder Flughafen.
 *
 * <p>Ein Flughafen wird über seinen IATA-Code erkannt (3 Buchstaben, z. B. HAM); kennt das
 * Verzeichnis den Code, ergibt die Anwendung Name, Stadt und Koordinaten und {@link #resolved()}
 * ist wahr. Unbekannte Codes bleiben frei erfassbar – dann steht der Code als Name. Ohne Code ist
 * der Name Pflicht (Adresse, Bahnhof, Hafen).
 *
 * @param code     IATA-Code eines Flughafens; leer bei Adressen, Bahnhöfen, Häfen
 * @param name     Name des Flughafens aus dem Verzeichnis oder frei erfassen
 * @param city     Stadt des Flughafens aus dem Verzeichnis oder frei erfassen
 * @param resolved wahr, wenn Name, Stadt und Koordinaten aus dem Flughafen-Verzeichnis stammen
 */
public record RoutePlace(
        String code,
        String name,
        String city,
        BigDecimal latitude,
        BigDecimal longitude,
        boolean resolved) {

    private static final BigDecimal MIN_LAT = new BigDecimal("-90");
    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MIN_LNG = new BigDecimal("-180");
    private static final BigDecimal MAX_LNG = new BigDecimal("180");

    public RoutePlace {
        code = blankToNull(code);
        if (code != null) {
            code = code.toUpperCase(Locale.ROOT);
            if (!code.matches("[A-Z]{3}")) {
                throw new IllegalArgumentException("Ein Flughafencode hat 3 Buchstaben, z. B. HAM.");
            }
        }
        name = blankToNull(name);
        city = blankToNull(city);
        if (latitude != null && (latitude.compareTo(MIN_LAT) < 0 || latitude.compareTo(MAX_LAT) > 0)) {
            throw new IllegalArgumentException("Der Breitengrad muss zwischen -90 und 90 liegen.");
        }
        if (longitude != null && (longitude.compareTo(MIN_LNG) < 0 || longitude.compareTo(MAX_LNG) > 0)) {
            throw new IllegalArgumentException("Der Längengrad muss zwischen -180 und 180 liegen.");
        }
    }

    /** Ort ohne Code und Koordinaten – nur ein Name (Adresse, Bahnhof, Hafen). */
    public static RoutePlace named(String name, String city) {
        return new RoutePlace(null, name, city, null, null, false);
    }

    /** Wahr, wenn der Ort überhaupt einen Namen hat (frei erfasst, aus dem Verzeichnis oder der Code selbst). */
    public boolean isNamed() {
        return name != null;
    }

    /** Der Name, unter dem der Ort angezeigt wird; ohne Namen der Code. */
    public String displayName() {
        return name != null ? name : code;
    }

    /** Ohne Namen und Verzeichnis-Eintrag gilt der Code als Name. */
    public RoutePlace withCodeAsName() {
        return name == null && code != null ? new RoutePlace(code, code, city, latitude, longitude, false) : this;
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
