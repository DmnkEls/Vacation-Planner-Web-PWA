package com.dmnkels.vacationplanner.common.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Port für die Fristenliste einer Reise (#22): jedes Modul meldet die Termine, die es selbst verwaltet – das
 * Budget-Modul offene Zahlungen, Unterkünfte Storno- und Check-in-Termine. Beträge immer in Reiserwährung.
 */
public interface TripDeadlines {

    /** Eine Frist: Datum, Art (z. B. {@code BUDGET_PAYMENT}), Id des fachlichen Eintrags, Titel, Betrag in Reiserwährung. */
    record TripDeadline(LocalDate dueOn, String kind, UUID referenceId, String title, BigDecimal amountInTripCurrency) {
    }

    List<TripDeadline> deadlinesOf(UUID tripId);
}
