package com.dmnkels.vacationplanner.common.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Umriss einer Reise, wie ihn Module ohne Zugriff auf {@code trips} brauchen (#33): Titel, der feste Zeitraum
 * (in {@link #fact()}) und die gesammelten möglichen Zeiträume (#17).
 */
public record TripOutline(UUID tripId, String title, TripFact fact, List<PeriodOptionFact> periods) {

    public TripOutline {
        Objects.requireNonNull(tripId, "tripId");
        Objects.requireNonNull(fact, "fact");
        periods = List.copyOf(periods);
    }

    /** Hat die Reise einen festen Zeitraum (reserviert, festgelegt, gebucht oder archiviert)? */
    public boolean hasFixedPeriod() {
        return fact.hasPeriod();
    }

    /** Ein möglicher Zeitraum einer Reise (#17): von bis, und ob er bevorzugt ist. */
    public record PeriodOptionFact(UUID id, LocalDate startDate, LocalDate endDate, boolean preferred) {

        public PeriodOptionFact {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(startDate, "startDate");
            Objects.requireNonNull(endDate, "endDate");
        }
    }
}
