package com.dmnkels.vacationplanner.itinerary.infrastructure.persistence;

import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface RouteJpaRepository extends JpaRepository<RouteEntity, UUID> {

    List<RouteEntity> findByTripId(UUID tripId);

    List<RouteEntity> findByModeAndNumberIsNotNullAndDepartureLocalBetween(TravelMode mode, LocalDateTime from, LocalDateTime to);

    long countByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
