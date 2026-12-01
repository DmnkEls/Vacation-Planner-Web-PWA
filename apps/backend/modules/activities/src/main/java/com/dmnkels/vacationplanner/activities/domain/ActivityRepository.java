package com.dmnkels.vacationplanner.activities.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ActivityRepository {

    Activity save(Activity activity);

    Optional<Activity> findById(UUID id);

    /** Alle Aktivitäten der Reise: nach Datum, dann mit Uhrzeit vor den Ideen, dann in Listenfolge. */
    List<Activity> findByTripId(UUID tripId);

    long countByTripId(UUID tripId);

    void deleteById(UUID id);

    void deleteByTripId(UUID tripId);
}
