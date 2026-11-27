package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface TripPeriodOptionJpaRepository extends JpaRepository<TripPeriodOptionEntity, UUID> {

    List<TripPeriodOptionEntity> findByTripIdOrderByStartDateAscIdAsc(UUID tripId);

    List<TripPeriodOptionEntity> findByTripIdIn(Collection<UUID> tripIds);

    long deleteByTripId(UUID tripId);
}
