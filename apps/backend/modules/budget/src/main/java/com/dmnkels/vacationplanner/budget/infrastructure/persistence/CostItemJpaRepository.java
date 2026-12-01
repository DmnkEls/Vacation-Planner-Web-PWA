package com.dmnkels.vacationplanner.budget.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CostItemJpaRepository extends JpaRepository<CostItemEntity, UUID> {

    List<CostItemEntity> findByTripIdOrderByPositionAscCreatedAtAscIdAsc(UUID tripId);

    long countByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
