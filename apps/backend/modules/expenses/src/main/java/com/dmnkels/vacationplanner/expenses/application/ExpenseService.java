package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.expenses.domain.BalanceCalculator;
import com.dmnkels.vacationplanner.expenses.domain.Expense;
import com.dmnkels.vacationplanner.expenses.domain.ExpenseRepository;
import com.dmnkels.vacationplanner.expenses.domain.Transfer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ausgaben und Kostenteilung. Berechtigungen prüft der Controller (ADR-0007). */
@Service
public class ExpenseService {

    private final ExpenseRepository expenses;
    /** „Heute“ in {@code app.time-zone} (#80), nicht in der Zone des Containers (UTC). */
    private final Clock clock;

    public ExpenseService(ExpenseRepository expenses, Clock clock) {
        this.expenses = expenses;
        this.clock = clock;
    }

    @Transactional
    public Expense record(UUID tripId, UUID payerId, BigDecimal amount, String description,
                          LocalDate date, List<UUID> participants) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Der Betrag muss größer als 0 sein.");
        }
        List<UUID> split = participants == null || participants.isEmpty()
                ? List.of(payerId)
                : participants.stream().distinct().toList();
        Expense e = new Expense(UUID.randomUUID(), tripId, payerId, amount, description,
                date == null ? LocalDate.now(clock) : date, split);
        return expenses.save(e);
    }

    /** Löscht eine Ausgabe des Trips; Salden und Ausgleich ergeben sich danach automatisch neu. */
    @Transactional
    public void remove(UUID tripId, UUID expenseId) {
        Expense e = expenses.findById(expenseId)
                .filter(x -> x.tripId().equals(tripId))
                .orElseThrow(() -> new ExpenseNotFoundException(expenseId));
        expenses.deleteById(e.id());
    }

    @Transactional(readOnly = true)
    public List<Expense> findByTrip(UUID tripId) {
        return expenses.findByTripId(tripId);
    }

    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> balances(UUID tripId) {
        return BalanceCalculator.balances(expenses.findByTripId(tripId));
    }

    @Transactional(readOnly = true)
    public List<Transfer> settlements(UUID tripId) {
        return BalanceCalculator.settlements(balances(tripId));
    }

    /** Räumt alle Ausgaben eines gelöschten Trips auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        expenses.deleteByTripId(tripId);
    }
}
