package com.dmnkels.vacationplanner.packing.domain;

import java.util.UUID;

public record PackingItem(UUID id, UUID tripId, String text, boolean checked) {

    public PackingItem toggled() {
        return new PackingItem(id, tripId, text, !checked);
    }
}
