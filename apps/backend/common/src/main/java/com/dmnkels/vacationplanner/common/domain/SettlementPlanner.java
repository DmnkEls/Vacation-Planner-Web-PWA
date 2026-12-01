package com.dmnkels.vacationplanner.common.domain;

import java.math.BigDecimal;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ausgleichsvorschlag „wer zahlt wem“ aus Saldoen: gieriger Abgleich des größten Schuldners mit dem größten
 * Gläubiger, höchstens (Anzahl Beteiligter − 1) Überweisungen, reproduzierbar bei gleichen Beträgen (dann nach
 * Nutzer-Id). Die Summe aller Salden muss 0 sein – wer mehr ausgezahlt hat, als er tragen muss, bekommt zurück.
 * Gemeinsam für die Ausgaben ({@code expenses}) und die Kostenverteilung (#27); gerechnet wird in Cent (ADR-0012).
 */
public final class SettlementPlanner {
    /** Eine vorgeschlagene Überweisung: {@code from} zahlt {@code amount} an {@code to}. */
    public record Transfer(UUID from, UUID to, BigDecimal amount) {
    }

    private SettlementPlanner() {
    }

    public static List<Transfer> plan(Map<UUID, BigDecimal> balances) {
        List<Map.Entry<UUID, Long>> creditors = new ArrayList<>();
        List<Map.Entry<UUID, Long>> debtors = new ArrayList<>();
        balances.forEach((user, amount) -> {
            long c = Money.of(amount).cents();
            if (c > 0) {
                creditors.add(new AbstractMap.SimpleEntry<>(user, c));
            } else if (c < 0) {
                debtors.add(new AbstractMap.SimpleEntry<>(user, -c));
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
            transfers.add(new Transfer(debtor.getKey(), creditor.getKey(), Money.ofCents(pay).toBigDecimal()));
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

    /**
     * Prüft, dass eine Überweisungsliste die Salden exakt ausgleicht: wer zahlt, dessen Saldo steigt um den Betrag,
     * wer erhält, dessen sinkt – am Ende ist jeder Saldo 0. Für Tests.
     */
    public static boolean settles(List<Transfer> transfers, Map<UUID, BigDecimal> balances) {
        Map<UUID, Long> after = new LinkedHashMap<>();
        balances.forEach((user, amount) -> after.put(user, Money.of(amount).cents()));
        for (Transfer t : transfers) {
            after.merge(t.from(), Money.of(t.amount()).cents(), Long::sum);
            after.merge(t.to(), -Money.of(t.amount()).cents(), Long::sum);
        }
        return after.values().stream().allMatch(c -> c == 0);
    }
}
