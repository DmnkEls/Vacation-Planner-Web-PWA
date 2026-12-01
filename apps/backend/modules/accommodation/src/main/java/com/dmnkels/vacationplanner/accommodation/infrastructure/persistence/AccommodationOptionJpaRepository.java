package com.dmnkels.vacationplanner.accommodation.infrastructure.persistence;

import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccommodationOptionJpaRepository extends JpaRepository<AccommodationOptionEntity, UUID> {

    List<AccommodationOptionEntity> findByTripIdOrderByPositionAscCreatedAtAscIdAsc(UUID tripId);

    long countByTripId(UUID tripId);

    long countByTripIdAndStatus(UUID tripId, OptionStatus status);

    void deleteByTripId(UUID tripId);
}
