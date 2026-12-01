package com.dmnkels.vacationplanner.packing.domain;

import java.util.UUID;

/** Eintrag einer Packliste; {@code position} ist die Reihenfolge innerhalb der Reise (#50). */
public record PackingItem(UUID id, UUID tripId, String text, boolean checked, int position) {

    public PackingItem(UUID id, UUID tripId, String text, boolean checked) {
        this(id, tripId, text, checked, 0);
    }

    public PackingItem toggled() {
        return new PackingItem(id, tripId, text, !checked, position);
    }
}
