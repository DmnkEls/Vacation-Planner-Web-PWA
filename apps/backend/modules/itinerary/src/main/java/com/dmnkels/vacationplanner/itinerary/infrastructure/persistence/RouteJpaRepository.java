package com.dmnkels.vacationplanner.itinerary.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RouteJpaRepository extends JpaRepository<RouteEntity, UUID> {

    List<RouteEntity> findByTripId(UUID tripId);

    long countByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
