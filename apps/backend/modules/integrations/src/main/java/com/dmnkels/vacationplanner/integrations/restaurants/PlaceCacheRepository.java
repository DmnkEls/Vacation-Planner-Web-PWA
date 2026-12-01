package com.dmnkels.vacationplanner.integrations.restaurants;

import java.time.Instant;
import java.util.Optional;

/** Zwischenspeicher für Umkreis-Ergebnisse; hält keine Nutzer- oder Reisedaten (ADR-0015: Ergebnisse müssen gespeichert werden). */
public interface PlaceCacheRepository {

    Optional<PlaceCacheEntry> find(String key);

    void save(PlaceCacheEntry entry);

    /** Einträge, die vor diesem Zeitpunkt geholt wurden, entfernen. */
    void deleteOlderThan(Instant before);
}
