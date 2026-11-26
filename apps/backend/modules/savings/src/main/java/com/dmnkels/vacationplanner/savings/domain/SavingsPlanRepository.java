package com.dmnkels.vacationplanner.savings.domain;

import java.util.Optional;
import java.util.UUID;

public interface SavingsPlanRepository {

    SavingsPlan save(SavingsPlan plan);

    Optional<SavingsPlan> findById(UUID id);

    Optional<SavingsPlan> findByTripIdAndUserId(UUID tripId, UUID userId);

    java.util.List<SavingsPlan> findByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
