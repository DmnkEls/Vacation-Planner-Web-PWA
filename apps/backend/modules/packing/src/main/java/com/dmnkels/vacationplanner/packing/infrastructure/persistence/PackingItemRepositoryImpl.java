package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingItemRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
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
        e.setPosition(item.position());
        return toDomain(jpa.save(e));
    }

    @Override
    public Optional<PackingItem> findById(UUID id) {
        return jpa.findById(id).map(PackingItemRepositoryImpl::toDomain);
    }

    @Override
    public List<PackingItem> findByTripId(UUID tripId) {
        return jpa.findByTripId(tripId).stream().map(PackingItemRepositoryImpl::toDomain).toList();
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    private static PackingItem toDomain(PackingItemEntity e) {
        return new PackingItem(e.getId(), e.getTripId(), e.getText(), e.isChecked(), e.getPosition());
    }
}
