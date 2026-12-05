package com.dmnkels.vacationplanner.integrations.restaurants;

/** Holt Objekte im Umkreis als rohe Overpass-Antwort (JSON); wirft, wenn kein Server antwortet. */
public interface OverpassClient {

    /** Speisebetriebe (#24). */
    String fetchFood(double lat, double lon, int radiusM);

    /** Orte für Aktivitäten (#109), Abfrage siehe {@link Sights#QUERY}. */
    String fetchSights(double lat, double lon, int radiusM);

    /** Land, in dem der Punkt liegt (#118): Fläche mit {@code admin_level=2} und {@code ISO3166-1}, nur Tags. */
    String fetchCountry(double lat, double lon);
}
