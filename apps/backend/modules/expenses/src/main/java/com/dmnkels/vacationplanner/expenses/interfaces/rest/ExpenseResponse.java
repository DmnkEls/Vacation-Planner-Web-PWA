package com.dmnkels.vacationplanner.expenses.interfaces.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ExpenseResponse(
        UUID id, UUID tripId, UUID payerId, BigDecimal amount,
        String description, LocalDate date, List<UUID> participants) {
}
