package com.dmnkels.vacationplanner.deadlines.interfaces.rest;

import com.dmnkels.vacationplanner.deadlines.domain.Deadlines;

import java.time.LocalDate;
import java.util.List;

/**
 * Fristenliste mit dem Bezugstag {@code today} (Rechenzeit; danach richten sich die Stände) und den
 * Erinnerungs-Abständen der Reise; die Fristen sind nach Datum sortiert.
 */
public record DeadlinesResponse(LocalDate today, List<Integer> reminderDays, List<DeadlineResponse> deadlines) {

    public static DeadlinesResponse from(Deadlines deadlines) {
        return new DeadlinesResponse(deadlines.today(), deadlines.reminderDays(),
                deadlines.deadlines().stream().map(DeadlineResponse::from).toList());
    }
}
