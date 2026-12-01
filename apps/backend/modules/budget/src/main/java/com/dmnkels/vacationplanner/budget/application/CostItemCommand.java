package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Was Anlegen und Ändern einer Kostenposition übergeben – eine Position wird immer als Ganzes ersetzt. */
public record CostItemCommand(CostCategory category, String title, ReferenceType referenceType, UUID referenceId,
                              BigDecimal estimate, BigDecimal actual, String currency, BigDecimal exchangeRate,
                              UUID bookedBy, List<PaymentCommand> payments) {

    public record PaymentCommand(UUID id, LocalDate date, BigDecimal amount, LocalDate paidOn, UUID paidBy) {
    }
}
