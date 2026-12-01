package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.budget.domain.Payment;
import com.dmnkels.vacationplanner.common.domain.CostSplitSource;
import com.dmnkels.vacationplanner.common.domain.SplitCost;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Meldet die Kostenpositionen einer Reise an die Kostenverteilung (#27): zu tragen ist der Betrag, der zählt (Ist,
 * sobald gebucht, sonst Soll) in Reiserwährung; gezahlt hat, wer laut Zahlung bezahlt hat – auch was über den
 * Betrag hinausgezahlt wurde. Die Verteilung kommt von der Position.
 */
@Component
public class BudgetCostSplit implements CostSplitSource {
    public static final String SOURCE = "BUDGET";

    private final BudgetService budget;

    public BudgetCostSplit(BudgetService budget) {
        this.budget = budget;
    }

    @Override
    public List<SplitCost> costsOf(UUID tripId) {
        return budget.list(tripId).stream().map(item -> {
            Map<UUID, BigDecimal> paidBy = new HashMap<>();
            for (Payment payment : item.payments()) {
                if (payment.isPaid() && payment.paidBy() != null) {
                    paidBy.merge(payment.paidBy(), item.amount().toTripCurrency(payment.amount()), BigDecimal::add);
                }
            }
            return new SplitCost(item.id(), SOURCE, item.title(), item.effectiveInTripCurrency().toBigDecimal(),
                    item.paidInTripCurrency().toBigDecimal(), paidBy, item.distribution());
        }).toList();
    }
}
