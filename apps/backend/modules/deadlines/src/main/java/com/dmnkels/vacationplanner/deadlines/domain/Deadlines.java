package com.dmnkels.vacationplanner.deadlines.domain;

import java.time.LocalDate;
import java.util.List;

/** Die Fristenliste einer Reise (#22): der Bezugstag für die Stände, die Erinnerungs-Abstände und die Fristen nach Datum sortiert. */
public record Deadlines(LocalDate today, List<Integer> reminderDays, List<Deadline> deadlines) {
}
