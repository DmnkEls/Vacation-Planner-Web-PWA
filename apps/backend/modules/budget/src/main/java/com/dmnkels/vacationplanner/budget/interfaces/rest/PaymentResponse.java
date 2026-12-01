package com.dmnkels.vacationplanner.budget.interfaces.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Zahlung einer Kostenposition, Betrag in der Währung der Position. */
public record PaymentResponse(UUID id, LocalDate date, BigDecimal amount, LocalDate paidOn, UUID paidBy) {
}
