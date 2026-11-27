package com.dmnkels.vacationplanner.trips.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Ein möglicher Zeitraum einer Reise (#17): Ideen sammeln mehrere Zeiträume, von denen höchstens
 * einer bevorzugt ist. Unveränderliches Wertobjekt; die Regeln (höchstens ein bevorzugter, nur bei
 * Ideen und reservierten Reisen) erzwingt das Aggregat {@link Trip}.
 */
public record PeriodOption(UUID id, LocalDate startDate, LocalDate endDate, boolean preferred) {

    public PeriodOption {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(startDate, "startDate");
        Objects.requireNonNull(endDate, "endDate");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("Das Enddatum darf nicht vor dem Startdatum liegen.");
        }
    }

    /** Deckt der Zeitraum genau diese Tage ab? */
    public boolean spans(LocalDate start, LocalDate end) {
        return startDate.equals(start) && endDate.equals(end);
    }

    public long days() {
        return ChronoUnit.DAYS.between(startDate, endDate) + 1;
    }

    public PeriodOption withPreferred(boolean value) {
        return new PeriodOption(id, startDate, endDate, value);
    }

    public PeriodOption withPeriod(LocalDate start, LocalDate end) {
        return new PeriodOption(id, start, end, preferred);
    }
}
