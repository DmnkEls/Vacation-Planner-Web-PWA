package com.dmnkels.vacationplanner.savings.application;

import java.util.UUID;

public class SavingsPlanNotFoundException extends RuntimeException {
    private final UUID planId;

    public SavingsPlanNotFoundException(UUID planId) {
        super("Sparplan nicht gefunden: " + planId);
        this.planId = planId;
    }

    public UUID planId() {
        return planId;
    }
}
