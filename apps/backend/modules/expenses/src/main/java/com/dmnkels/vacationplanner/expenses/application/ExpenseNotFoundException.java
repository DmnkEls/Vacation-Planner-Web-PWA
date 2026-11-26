package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

public class ExpenseNotFoundException extends NotFoundException {

    public ExpenseNotFoundException(UUID expenseId) {
        super("Ausgabe nicht gefunden: " + expenseId);
    }
}
