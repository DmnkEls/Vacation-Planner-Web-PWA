package com.dmnkels.vacationplanner.deadlines.domain;

import java.util.Objects;
import java.util.UUID;

/** Schlüssel einer Frist innerhalb einer Reise: Art und Id des fachlichen Eintrags. */
public record DeadlineRef(String kind, UUID referenceId) {
    public DeadlineRef {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(referenceId, "referenceId");
    }
}
