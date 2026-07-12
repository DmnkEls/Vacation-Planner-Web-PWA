package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingItemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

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
        return items.save(new PackingItem(UUID.randomUUID(), tripId, text, false));
    }

    @Transactional(readOnly = true)
    public List<PackingItem> list(UUID tripId) {
        return items.findByTripId(tripId);
    }

    @Transactional
    public void toggle(UUID id) {
        items.toggleChecked(id);
    }

    @Transactional
    public void remove(UUID id) {
        items.deleteById(id);
    }
}
