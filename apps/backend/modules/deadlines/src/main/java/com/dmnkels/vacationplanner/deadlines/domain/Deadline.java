package com.dmnkels.vacationplanner.deadlines.domain;

import com.dmnkels.vacationplanner.common.domain.TripDeadlines;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Eine Frist der Liste (#22): was, wann, wie viel Geld – und in welchem Stand sie heute ist. Gemeldet von einem
 * Fachmodul über {@link TripDeadlines}; die Liste rechnet nur den Stand aus und legt das Häkchen dazu.
 *
 * @param tripId         Reise, zu der die Frist gehört
 * @param kind           Art der Frist, z. B. {@code BUDGET_PAYMENT}; zusammen mit {@code referenceId} der Schlüssel
 * @param referenceId    Id des fachlichen Eintrags (Zahlung, Unterkunft, Strecke)
 * @param doneOn         Tag der Erledigung – vom Fachmodul gemeldet oder in der Liste angehakt; leer bei offen/verpasst
 * @param doneBySource   wahr, wenn das Fachmodul den Termin selbst führt (z. B. Bezahltag einer Zahlung) und das
 *                       Häkchen in der Liste deshalb nur anzeigt
 */
public record Deadline(UUID tripId, String kind, UUID referenceId, String title, LocalDate dueOn,
                       BigDecimal amountInTripCurrency, DeadlineStatus status, LocalDate doneOn,
                       boolean doneBySource) {

    public static Deadline of(UUID tripId, TripDeadlines.TripDeadline source, LocalDate today, LocalDate doneMark) {
        LocalDate doneOn = source.doneOn() != null ? source.doneOn() : doneMark;
        return new Deadline(tripId, source.kind(), source.referenceId(), source.title(), source.dueOn(),
                source.amountInTripCurrency(), statusOf(source.dueOn(), doneOn, today), doneOn,
                source.doneOn() != null);
    }

    /** Erledigt schlägt verpasst; sonst ist eine Frist vor dem heutigen Tag verpasst. */
    public static DeadlineStatus statusOf(LocalDate dueOn, LocalDate doneOn, LocalDate today) {
        if (doneOn != null) {
            return DeadlineStatus.DONE;
        }
        return dueOn.isBefore(today) ? DeadlineStatus.MISSED : DeadlineStatus.OPEN;
    }
}
