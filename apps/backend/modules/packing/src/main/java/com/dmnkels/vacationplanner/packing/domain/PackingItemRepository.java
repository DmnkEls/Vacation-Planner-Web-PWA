package com.dmnkels.vacationplanner.packing.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PackingItemRepository {

    PackingItem save(PackingItem item);

    Optional<PackingItem> findById(UUID id);

    List<PackingItem> findByTripId(UUID tripId);

    void deleteById(UUID id);

    void deleteByTripId(UUID tripId);
}
