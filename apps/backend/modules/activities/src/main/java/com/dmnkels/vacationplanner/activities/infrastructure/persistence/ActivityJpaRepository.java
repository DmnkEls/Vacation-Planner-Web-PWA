package com.dmnkels.vacationplanner.activities.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ActivityJpaRepository extends JpaRepository<ActivityEntity, UUID> {

    /** Nach Datum, dann mit Uhrzeit vor den Ideen (NULL kommt zuletzt), dann in Listenfolge. */
    List<ActivityEntity> findByTripIdOrderByActivityDateAscStartTimeAscPositionAscIdAsc(UUID tripId);

    long countByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
