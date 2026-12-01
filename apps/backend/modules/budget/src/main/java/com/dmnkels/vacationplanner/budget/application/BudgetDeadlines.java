package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Meldet die Zahlungen einer Reise an die Fristenliste (#22) – bezahlte mit Bezahltag. */
@Component
public class BudgetDeadlines implements TripDeadlines {

    public static final String KIND = "BUDGET_PAYMENT";

    private final BudgetService service;

    public BudgetDeadlines(BudgetService service) {
        this.service = service;
    }

    @Override
    public List<TripDeadline> deadlinesOf(UUID tripId) {
        return service.deadlines(tripId);
    }
}
