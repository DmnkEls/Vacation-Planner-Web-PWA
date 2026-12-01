package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.domain.BudgetSummary;
import com.dmnkels.vacationplanner.budget.domain.CostCategory;

import java.math.BigDecimal;

/** Summen einer Kategorie in Reiserwährung (Felder wie {@link TotalsResponse}); nur Kategorien mit Positionen. */
public record CategoryTotalsResponse(CostCategory category, BigDecimal estimated, BigDecimal booked, BigDecimal total,
                                     BigDecimal paid, BigDecimal open) {

    public static CategoryTotalsResponse from(BudgetSummary.CategoryTotals entry) {
        return new CategoryTotalsResponse(entry.category(), entry.totals().estimatedAsDecimal(),
                entry.totals().bookedAsDecimal(), entry.totals().totalAsDecimal(), entry.totals().paidAsDecimal(),
                entry.totals().openAsDecimal());
    }
}
