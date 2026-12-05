package com.dmnkels.vacationplanner.integrations.restaurants;

/** Holt Objekte im Umkreis als rohe Overpass-Antwort (JSON); wirft, wenn kein Server antwortet. */
public interface OverpassClient {

    /** Speisebetriebe (#24). */
    String fetchFood(double lat, double lon, int radiusM);

    /** Orte für Aktivitäten (#109), Abfrage siehe {@link Sights#QUERY}. */
    String fetchSights(double lat, double lon, int radiusM);
}
