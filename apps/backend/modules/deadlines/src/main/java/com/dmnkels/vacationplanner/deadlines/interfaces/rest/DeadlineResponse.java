package com.dmnkels.vacationplanner.deadlines.interfaces.rest;

import com.dmnkels.vacationplanner.deadlines.domain.Deadline;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Eine Frist der Liste. {@code status}: {@code OPEN}, {@code DONE} oder {@code MISSED}. Ist {@code doneBySource}
 * wahr, führt das Fachmodul den Termin selbst (z. B. Bezahltag einer Zahlung) – das Häkchen zeigt dann nur an.
 *
 * @param amountInTripCurrency Betrag in Reiserwährung; leer bei Terminen ohne Geld
 */
public record DeadlineResponse(
        UUID tripId,
        String kind,
        UUID referenceId,
        String title,
        LocalDate dueOn,
        BigDecimal amountInTripCurrency,
        String status,
        LocalDate doneOn,
        boolean doneBySource) {

    public static DeadlineResponse from(Deadline deadline) {
        return new DeadlineResponse(deadline.tripId(), deadline.kind(), deadline.referenceId(), deadline.title(),
                deadline.dueOn(), deadline.amountInTripCurrency(), deadline.status().name(), deadline.doneOn(),
                deadline.doneBySource());
    }
}
