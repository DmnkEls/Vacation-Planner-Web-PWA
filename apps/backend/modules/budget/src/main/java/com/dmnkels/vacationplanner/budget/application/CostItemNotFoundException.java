package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

public class CostItemNotFoundException extends NotFoundException {

    public CostItemNotFoundException(UUID itemId) {
        super("Kostenposition nicht gefunden: " + itemId);
    }
}
