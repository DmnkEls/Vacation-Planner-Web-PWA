package com.dmnkels.vacationplanner.savings.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

public class SavingsPlanNotFoundException extends NotFoundException {

    private final UUID planId;

    public SavingsPlanNotFoundException(UUID planId) {
        super("Sparplan nicht gefunden: " + planId);
        this.planId = planId;
    }

    public UUID planId() {
        return planId;
    }
}
