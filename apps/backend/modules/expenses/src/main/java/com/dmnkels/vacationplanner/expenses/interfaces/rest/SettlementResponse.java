package com.dmnkels.vacationplanner.expenses.interfaces.rest;

import java.math.BigDecimal;
import java.util.UUID;

/** Vorgeschlagene Überweisung: {@code from} zahlt {@code amount} an {@code to}. */
public record SettlementResponse(UUID from, UUID to, BigDecimal amount) {
}
