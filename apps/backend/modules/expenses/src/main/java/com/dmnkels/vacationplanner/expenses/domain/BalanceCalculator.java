package com.dmnkels.vacationplanner.expenses.domain;

import com.dmnkels.vacationplanner.common.domain.Money;
import com.dmnkels.vacationplanner.common.domain.SettlementPlanner;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kostenteilung, rechnet ausschließlich mit {@link Money} (ganze Cent): Es geht kein Cent verloren,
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
            Money total = Money.of(e.amount());
            List<Money> shares = total.allocate(parts.size());

            cents.merge(e.payerId(), total.cents(), Long::sum);
            for (int i = 0; i < parts.size(); i++) {
                cents.merge(parts.get(i), -shares.get(i).cents(), Long::sum);
            }
        }
        Map<UUID, BigDecimal> result = new LinkedHashMap<>();
        cents.forEach((user, c) -> result.put(user, Money.ofCents(c).toBigDecimal()));
        return result;
    }

    /**
     * Ausgleichsvorschlag „wer zahlt wem“: der gemeinsame Planer in {@code common} (gieriger Abgleich des größten
     * Schuldners mit dem größten Gläubiger, höchstens Anzahl Beteiligter − 1 Überweisungen) – dieselbe Regel wie
     * in der Kostenverteilung (#27), damit beide Listen zusammenpassen.
     */
    public static List<Transfer> settlements(Map<UUID, BigDecimal> balances) {
        return SettlementPlanner.plan(balances).stream().map(t -> new Transfer(t.from(), t.to(), t.amount())).toList();
    }
}
