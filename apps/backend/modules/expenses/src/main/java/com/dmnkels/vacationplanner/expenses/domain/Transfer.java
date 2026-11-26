package com.dmnkels.vacationplanner.expenses.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Eine vorgeschlagene Überweisung zum Ausgleich der Salden. */
public record Transfer(UUID from, UUID to, BigDecimal amount) {
}
