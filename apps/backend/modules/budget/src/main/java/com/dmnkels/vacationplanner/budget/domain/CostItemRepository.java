package com.dmnkels.vacationplanner.budget.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port des Budget-Moduls: Kostenpositionen je Reise, in Anlegereihenfolge. */
public interface CostItemRepository {

    Optional<CostItem> findById(UUID id);

    List<CostItem> findByTripId(UUID tripId);

    long countByTripId(UUID tripId);

    CostItem save(CostItem item);

    void deleteById(UUID id);

    void deleteByTripId(UUID tripId);
}
