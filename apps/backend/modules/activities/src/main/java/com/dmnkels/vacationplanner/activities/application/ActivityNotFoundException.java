package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

/** Aktivität existiert nicht (oder gehört zu einer anderen Reise) – nach außen 404. */
public class ActivityNotFoundException extends NotFoundException {

    public ActivityNotFoundException(UUID id) {
        super("Aktivität nicht gefunden: " + id);
    }
}
