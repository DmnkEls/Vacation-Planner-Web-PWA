package com.dmnkels.vacationplanner.expenses.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Eine gemeinsame Ausgabe: {@code payer} hat {@code amount} bezahlt, anteilig geteilt
 * unter {@code participants}. Balance: jeder Teilnehmer schuldet amount/N, der Zahler
 * bekommt amount/N gutgeschrieben (sich selbst also netto amount - amount/N).
 */
public record Expense(
        UUID id,
        UUID tripId,
        UUID payerId,
        BigDecimal amount,
        String description,
        LocalDate date,
        List<UUID> participants) {
}
