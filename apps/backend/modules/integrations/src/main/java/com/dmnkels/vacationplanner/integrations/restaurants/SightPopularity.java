package com.dmnkels.vacationplanner.integrations.restaurants;

import java.util.List;

/**
 * Ergänzt Orte um die Zahl der Wikipedia-Sprachen (#109) – Grundlage für „Bekannte zuerst“. Fehlt sie (Dienst aus,
 * kein Wikidata-Eintrag), bleibt der Ort unverändert; die Liste darf daran nie scheitern.
 */
public interface SightPopularity {

    List<Place> enrich(List<Place> places);
}
