package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingItemRepository;
import com.dmnkels.vacationplanner.packing.domain.PackingText;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
        return items.save(new PackingItem(UUID.randomUUID(), tripId, text.trim(), false, nextPosition(tripId)));
    }

    /**
     * Hängt Texte ans Ende der Packliste (#50: Vorlage anhängen). Was dort schon steht – unabhängig von
     * Groß-/Kleinschreibung – wird übersprungen, damit nichts doppelt kommt. Liefert die neu angelegten
     * Einträge in der Reihenfolge der Texte.
     */
    @Transactional
    public List<PackingItem> appendAll(UUID tripId, List<String> texts) {
        List<PackingItem> existing = items.findByTripId(tripId);
        Set<String> present = new HashSet<>();
        existing.forEach(i -> present.add(PackingText.key(i.text())));
        int position = nextPosition(existing);
        List<PackingItem> created = new ArrayList<>();
        for (String text : texts) {
            String value = PackingText.clean(text);
            if (!present.add(PackingText.key(value))) {
                continue;
            }
            created.add(items.save(new PackingItem(UUID.randomUUID(), tripId, value, false, position++)));
        }
        return created;
    }

    /** Texte der Packliste in Reihenfolge – die Grundlage, wenn daraus eine Vorlage wird (#50). */
    @Transactional(readOnly = true)
    public List<String> textsOf(UUID tripId) {
        return list(tripId).stream().map(PackingItem::text).toList();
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

    /** Neue Einträge kommen ans Ende: hinter der höchsten Stelle der Liste (ältere Einträge stehen bei 0). */
    private int nextPosition(UUID tripId) {
        return nextPosition(items.findByTripId(tripId));
    }

    private static int nextPosition(List<PackingItem> existing) {
        return existing.stream().mapToInt(PackingItem::position).max().orElse(-1) + 1;
    }
}
