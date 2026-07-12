package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.expenses.domain.BalanceCalculator;
import com.dmnkels.vacationplanner.expenses.domain.Expense;
import com.dmnkels.vacationplanner.expenses.domain.ExpenseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ExpenseService {

    private final ExpenseRepository expenses;

    public ExpenseService(ExpenseRepository expenses) {
        this.expenses = expenses;
    }

    @Transactional
    public Expense record(UUID tripId, UUID payerId, BigDecimal amount, String description,
                           LocalDate date, List<UUID> participants) {
        Expense e = new Expense(UUID.randomUUID(), tripId, payerId, amount, description,
                date == null ? LocalDate.now() : date,
                participants == null || participants.isEmpty() ? List.of(payerId) : participants);
        return expenses.save(e);
    }

    @Transactional(readOnly = true)
    public List<Expense> findByTrip(UUID tripId) {
        return expenses.findByTripId(tripId);
    }

    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> balances(UUID tripId) {
        return BalanceCalculator.balances(expenses.findByTripId(tripId));
    }
}
