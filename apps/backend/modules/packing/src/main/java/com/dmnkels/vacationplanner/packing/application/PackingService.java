package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingItemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Packliste je Trip. Jede Änderung an einem Eintrag nennt die tripId mit: ein Eintrag aus
 * einem anderen Trip wird wie „nicht vorhanden" behandelt (schützt vor ID-Raten, ADR-0007).
 */
@Service
public class PackingService {

    private final PackingItemRepository items;

    public PackingService(PackingItemRepository items) {
        this.items = items;
    }

    @Transactional
    public PackingItem add(UUID tripId, String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Pack-Text darf nicht leer sein.");
        }
        return items.save(new PackingItem(UUID.randomUUID(), tripId, text.trim(), false));
    }

    @Transactional(readOnly = true)
    public List<PackingItem> list(UUID tripId) {
        return items.findByTripId(tripId);
    }

    @Transactional
    public PackingItem toggle(UUID tripId, UUID itemId) {
        return items.save(load(tripId, itemId).toggled());
    }

    @Transactional
    public void remove(UUID tripId, UUID itemId) {
        items.deleteById(load(tripId, itemId).id());
    }

    /** Räumt die Packliste eines gelöschten Trips auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        items.deleteByTripId(tripId);
    }

    private PackingItem load(UUID tripId, UUID itemId) {
        return items.findById(itemId)
                .filter(i -> i.tripId().equals(tripId))
                .orElseThrow(() -> new PackingItemNotFoundException(itemId));
    }
}
