package com.dmnkels.vacationplanner.expenses.domain;

import java.util.List;
import java.util.UUID;

public interface ExpenseRepository {

    Expense save(Expense expense);

    List<Expense> findByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
