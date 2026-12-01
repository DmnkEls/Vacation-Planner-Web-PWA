package com.dmnkels.vacationplanner.budget.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CostItemShareJpaRepository extends JpaRepository<CostItemShareEntity, CostItemShareEntity.Key> {
    List<CostItemShareEntity> findByCostItemIdIn(List<UUID> costItemIds);

    void deleteByCostItemId(UUID costItemId);
}
