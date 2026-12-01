package com.dmnkels.vacationplanner.common.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Eckdaten einer Reise, wie andere Fachmodule sie sehen: die Reiserwährung (ISO-4217) und – sobald
 * festgelegt – der Reisezeitraum. Ohne Zeitraum ist {@link #hasPeriod()} falsch.
 */
public record TripFact(String currency, LocalDate startDate, LocalDate endDate) {

    public TripFact {
        Objects.requireNonNull(currency, "currency");
    }

    public boolean hasPeriod() {
        return startDate != null && endDate != null;
    }
}
