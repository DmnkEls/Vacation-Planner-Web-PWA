package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.CostSplitSource;
import com.dmnkels.vacationplanner.common.domain.SplitCost;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Meldet die gemeinsamen Ausgaben einer Reise an die Kostenverteilung (#27): jede Ausgabe ist vollständig vom
 * Zahler getragen (also „gezahlt“) und wird gleichmäßig auf ihre Beteiligten verteilt – ohne Beteiligte auf den
 * Zahler allein, wie es die bisherige Kostenteilung der Ausgaben handhabt.
 */
@Component
public class ExpensesCostSplit implements CostSplitSource {
    public static final String SOURCE = "EXPENSE";

    private final ExpenseService expenses;

    public ExpensesCostSplit(ExpenseService expenses) {
        this.expenses = expenses;
    }

    @Override
    public List<SplitCost> costsOf(UUID tripId) {
        return expenses.findByTrip(tripId).stream().map(expense -> {
            List<UUID> participants = expense.participants() == null || expense.participants().isEmpty()
                    ? List.of(expense.payerId())
                    : expense.participants().stream().distinct().sorted().toList();
            Map<UUID, Integer> weights = new HashMap<>();
            participants.forEach(user -> weights.put(user, 1));
            Map<UUID, BigDecimal> paidBy = new HashMap<>();
            paidBy.merge(expense.payerId(), expense.amount(), BigDecimal::add);
            return new SplitCost(expense.id(), SOURCE, expense.description(), expense.amount(), expense.amount(),
                    paidBy, CostDistribution.shares(weights));
        }).toList();
    }
}
