package com.dmnkels.vacationplanner.common.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Port für die Fristenliste einer Reise (#22): jedes Modul meldet die Termine, die es selbst verwaltet – das
 * Budget-Modul seine Zahlungen, Unterkünfte Storno-, Check-in- und Zahlungstermine, Strecken das Boarding. Die Liste
 * fragt die Module bei jedem Lesen ab; nichts wird kopiert – ändert sich die Quelle, ändert sich die Frist.
 * Beträge immer in Reiserwährung.
 */
public interface TripDeadlines {

    /**
     * Eine Frist: Fälligkeit, Art (z. B. {@code BUDGET_PAYMENT}), Id des fachlichen Eintrags – eindeutig innerhalb der
     * Art, denn nach ihr merkt sich die Fristenliste das Erledigt-Häkchen –, Titel, Betrag in Reiserwährung (leer bei
     * Terminen ohne Geld) und das Datum, an dem das Fachmodul den Termin selbst als erledigt führt (z. B. der
     * Bezahltag einer Zahlung; leer, wenn das Modul nichts dergleichen kennt).
     */
    record TripDeadline(LocalDate dueOn, String kind, UUID referenceId, String title,
                        BigDecimal amountInTripCurrency, LocalDate doneOn) {
    }

    /** Alle Fristen der Reise, die dieses Modul verwaltet; leer, wenn es keine gibt. */
    List<TripDeadline> deadlinesOf(UUID tripId);
}
