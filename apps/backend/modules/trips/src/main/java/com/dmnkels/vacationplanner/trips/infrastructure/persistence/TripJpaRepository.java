package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TripJpaRepository extends JpaRepository<TripEntity, UUID> {
}
