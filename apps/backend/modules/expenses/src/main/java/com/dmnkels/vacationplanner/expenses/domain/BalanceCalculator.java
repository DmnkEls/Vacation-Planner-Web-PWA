package com.dmnkels.vacationplanner.expenses.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Saldenberechnung: Netto-Betrag pro Teilnehmer über alle Ausgaben eines Trips.
 * Positiv = bekommt Geld zurück, negativ = muss noch zahlen.
 */
public final class BalanceCalculator {

    private BalanceCalculator() {
    }

    public static Map<UUID, BigDecimal> balances(List<Expense> expenses) {
        Map<UUID, BigDecimal> net = new HashMap<>();
        for (Expense e : expenses) {
            int n = e.participants() == null || e.participants().isEmpty() ? 1 : e.participants().size();
            BigDecimal share = e.amount().divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
            // Zahler bekommt die volle Summe gutgeschrieben
            net.merge(e.payerId(), e.amount(), BigDecimal::add);
            // jeder Teilnehmer (auch Zahler, falls dabei) zahlt seinen Anteil
            for (UUID p : e.participants() == null ? List.<UUID>of() : e.participants()) {
                net.merge(p, share.negate(), BigDecimal::add);
            }
        }
        // auf 2 Nachkommastellen runden
        Map<UUID, BigDecimal> rounded = new HashMap<>();
        net.forEach((u, v) -> rounded.put(u, v.setScale(2, RoundingMode.HALF_UP)));
        return rounded;
    }
}
