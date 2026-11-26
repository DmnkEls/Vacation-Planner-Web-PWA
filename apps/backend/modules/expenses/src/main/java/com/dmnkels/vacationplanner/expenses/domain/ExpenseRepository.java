package com.dmnkels.vacationplanner.expenses.domain;

import java.util.List;
import java.util.UUID;

public interface ExpenseRepository {

    Expense save(Expense expense);

    List<Expense> findByTripId(UUID tripId);

    java.util.Optional<Expense> findById(UUID id);

    void deleteById(UUID id);

    void deleteByTripId(UUID tripId);
}
