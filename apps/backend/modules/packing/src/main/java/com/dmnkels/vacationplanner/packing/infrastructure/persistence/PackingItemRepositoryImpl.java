package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingItemRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class PackingItemRepositoryImpl implements PackingItemRepository {

    private final PackingItemJpaRepository jpa;

    public PackingItemRepositoryImpl(PackingItemJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public PackingItem save(PackingItem item) {
        PackingItemEntity e = new PackingItemEntity();
        e.setId(item.id());
        e.setTripId(item.tripId());
        e.setText(item.text());
        e.setChecked(item.checked());
        PackingItemEntity saved = jpa.save(e);
        return new PackingItem(saved.getId(), saved.getTripId(), saved.getText(), saved.isChecked());
    }

    @Override
    public List<PackingItem> findByTripId(UUID tripId) {
        return jpa.findByTripId(tripId).stream()
                .map(e -> new PackingItem(e.getId(), e.getTripId(), e.getText(), e.isChecked()))
                .toList();
    }

    @Override
    public void toggleChecked(UUID id) {
        jpa.toggleChecked(id);
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }
}
