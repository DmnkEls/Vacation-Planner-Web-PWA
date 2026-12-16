package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;

import java.util.UUID;

/**
 * Eintrag einer Packliste. {@code position} ist die gespeicherte Reihenfolge (#50) – ältere Einträge
 * stehen bei 0 und behalten ihre bisherige Folge.
 */
public record PackingItemResponse(UUID id, UUID tripId, String text, boolean checked, int position) {

    public static PackingItemResponse of(PackingItem i) {
        return new PackingItemResponse(i.id(), i.tripId(), i.text(), i.checked(), i.position());
    }
}
