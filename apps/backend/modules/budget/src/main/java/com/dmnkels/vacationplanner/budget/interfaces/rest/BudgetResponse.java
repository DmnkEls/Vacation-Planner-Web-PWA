package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.domain.BudgetSummary;

import java.util.List;

/** Budget einer Reise: Positionen in Anlegereihenfolge und die Summen dazu (gesamt und je Kategorie). */
public record BudgetResponse(List<CostItemResponse> items, TotalsResponse total, List<CategoryTotalsResponse> categories) {

    public static BudgetResponse from(BudgetSummary summary, List<CostItemResponse> items) {
        return new BudgetResponse(items, TotalsResponse.from(summary.total()),
                summary.categories().stream().map(CategoryTotalsResponse::from).toList());
    }
}
