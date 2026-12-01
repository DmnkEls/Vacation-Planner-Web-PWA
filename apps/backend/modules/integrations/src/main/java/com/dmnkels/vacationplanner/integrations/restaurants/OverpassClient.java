package com.dmnkels.vacationplanner.integrations.restaurants;

/** Holt Speisebetriebe im Umkreis als rohe Overpass-Antwort (JSON); wirft, wenn kein Server antwortet. */
public interface OverpassClient {

    String fetchFood(double lat, double lon, int radiusM);
}
