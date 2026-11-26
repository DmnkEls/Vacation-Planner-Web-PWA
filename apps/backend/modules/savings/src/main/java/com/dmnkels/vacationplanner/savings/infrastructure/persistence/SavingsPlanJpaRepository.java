package com.dmnkels.vacationplanner.savings.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavingsPlanJpaRepository extends JpaRepository<SavingsPlanEntity, UUID> {

    Optional<SavingsPlanEntity> findByTripIdAndUserId(UUID tripId, UUID userId);

    List<SavingsPlanEntity> findByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
