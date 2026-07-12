package com.dmnkels.vacationplanner.packing.domain;

import java.util.List;
import java.util.UUID;

public interface PackingItemRepository {
    PackingItem save(PackingItem item);
    List<PackingItem> findByTripId(UUID tripId);
    void toggleChecked(UUID id);
    void deleteById(UUID id);
}
