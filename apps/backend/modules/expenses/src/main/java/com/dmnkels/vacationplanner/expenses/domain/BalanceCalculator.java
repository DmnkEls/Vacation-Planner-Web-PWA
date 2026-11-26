package com.dmnkels.vacationplanner.expenses.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kostenteilung, rechnet ausschließlich in ganzen Cent (long): Es geht kein Cent verloren,
 * die Summe aller Salden ist immer exakt 0 (ADR-0012).
 *
 * <p>Teilt sich ein Betrag nicht glatt auf, bekommen die ersten Teilnehmer – in fester,
 * nach UUID sortierter Reihenfolge, damit das Ergebnis reproduzierbar ist – je einen Cent mehr.
 */
public final class BalanceCalculator {

    private BalanceCalculator() {
    }

    /** Saldo je Nutzer: positiv = bekommt Geld zurück, negativ = schuldet Geld. */
    public static Map<UUID, BigDecimal> balances(List<Expense> expenses) {
        Map<UUID, Long> cents = new LinkedHashMap<>();
        for (Expense e : expenses) {
            List<UUID> parts = e.participants() == null || e.participants().isEmpty()
                    ? List.of(e.payerId())
                    : e.participants().stream().distinct().sorted().toList();
            long total = toCents(e.amount());
            long base = total / parts.size();
            long remainder = total % parts.size();

            cents.merge(e.payerId(), total, Long::sum);
            for (int i = 0; i < parts.size(); i++) {
                long share = base + (i < remainder ? 1 : 0);
                cents.merge(parts.get(i), -share, Long::sum);
            }
        }
        Map<UUID, BigDecimal> result = new LinkedHashMap<>();
        cents.forEach((user, c) -> result.put(user, BigDecimal.valueOf(c, 2)));
        return result;
    }

    /**
     * Ausgleichsvorschlag „wer zahlt wem": gieriger Abgleich des größten Schuldners mit dem
     * größten Gläubiger. Erzeugt höchstens (Anzahl Beteiligter − 1) Überweisungen.
     */
    public static List<Transfer> settlements(Map<UUID, BigDecimal> balances) {
        List<Map.Entry<UUID, Long>> creditors = new ArrayList<>();
        List<Map.Entry<UUID, Long>> debtors = new ArrayList<>();
        balances.forEach((user, amount) -> {
            long c = toCents(amount);
            if (c > 0) {
                creditors.add(new java.util.AbstractMap.SimpleEntry<>(user, c));
            } else if (c < 0) {
                debtors.add(new java.util.AbstractMap.SimpleEntry<>(user, -c));
            }
        });
        Comparator<Map.Entry<UUID, Long>> byAmountDesc = Comparator
                .<Map.Entry<UUID, Long>, Long>comparing(Map.Entry::getValue).reversed()
                .thenComparing(Map.Entry::getKey);
        List<Transfer> transfers = new ArrayList<>();
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            creditors.sort(byAmountDesc);
            debtors.sort(byAmountDesc);
            Map.Entry<UUID, Long> creditor = creditors.get(0);
            Map.Entry<UUID, Long> debtor = debtors.get(0);
            long pay = Math.min(creditor.getValue(), debtor.getValue());
            transfers.add(new Transfer(debtor.getKey(), creditor.getKey(), BigDecimal.valueOf(pay, 2)));
            creditor.setValue(creditor.getValue() - pay);
            debtor.setValue(debtor.getValue() - pay);
            if (creditor.getValue() == 0) {
                creditors.remove(0);
            }
            if (debtor.getValue() == 0) {
                debtors.remove(0);
            }
        }
        return transfers;
    }

    private static long toCents(BigDecimal amount) {
        return amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
