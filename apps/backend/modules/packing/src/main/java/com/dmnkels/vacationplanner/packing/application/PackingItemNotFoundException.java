package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

public class PackingItemNotFoundException extends NotFoundException {

    public PackingItemNotFoundException(UUID itemId) {
        super("Packlisten-Eintrag nicht gefunden: " + itemId);
    }
}
