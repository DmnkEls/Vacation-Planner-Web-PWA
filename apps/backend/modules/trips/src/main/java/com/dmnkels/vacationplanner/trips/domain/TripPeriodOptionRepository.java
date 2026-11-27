package com.dmnkels.vacationplanner.trips.domain;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Port für die möglichen Zeiträume einer Reise (#17). Die Optionen gehören zum {@link Trip}-Aggregat,
 * werden aber über eigenen Port geladen und als Ganzes ersetzt – sie sind klein, und das Aggregat
 * erzwingt die Regeln (höchstens ein bevorzugter). Implementiert in der Infrastruktur (Spring Data JPA).
 */
public interface TripPeriodOptionRepository {

    List<PeriodOption> findByTripId(UUID tripId);

    /** Alle Optionen mehrerer Reisen, gruppiert nach Trip-ID; Reisen ohne Optionen fehlen in der Map. */
    Map<UUID, List<PeriodOption>> findByTripIds(Collection<UUID> tripIds);

    /** Ersetzt alle Optionen der Reise durch die übergebene Liste (auch leer). */
    void replaceAll(UUID tripId, List<PeriodOption> options);

    void deleteAll(UUID tripId);
}
