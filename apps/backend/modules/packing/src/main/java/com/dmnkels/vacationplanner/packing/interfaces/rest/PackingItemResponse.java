package com.dmnkels.vacationplanner.packing.interfaces.rest;

import java.util.UUID;

/**
 * Eintrag einer Packliste. {@code position} ist die gespeicherte Reihenfolge (#50) – ältere Einträge
 * stehen bei 0 und behalten ihre bisherige Folge.
 */
public record PackingItemResponse(UUID id, UUID tripId, String text, boolean checked, int position) {
}
