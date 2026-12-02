package com.dmnkels.vacationplanner.costsplit.domain;

import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.Money;
import com.dmnkels.vacationplanner.common.domain.SettlementPlanner;
import com.dmnkels.vacationplanner.common.domain.SplitCost;
import com.dmnkels.vacationplanner.common.domain.SplitMode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.UUID;

/**
 * Kostenverteilung einer Reise (#27): verteilt jeden Kostenbeitrag nach seiner Verteilung auf die Personen und rechnet
 * je Person, was sie zu tragen hat (Anteil), was sie schon bezahlt hat, was offen bleibt und was untereinander
 * auszugleichen ist. Rechnet ausschließlich mit {@link Money} in Cent – die Summe aller Differenzen ist damit exakt 0
 * (ADR-0012, ADR-0020).
 *
 * <p>Begriffe je Person:
 * <ul>
 *   <li><b>Anteil</b> – Summe der Anteile an allen Beiträgen (das Soll insgesamt).</li>
 *   <li><b>Gezahlt</b> – was die Person laut Zahlungen bzw. Ausgaben tatsächlich bezahlt hat.</li>
 *   <li><b>Offen</b> – Anteil an den noch nicht bezahlten Beträgen: was die Person noch aufbringen muss, ob an den
 *       Anbieter oder als Ausgleich an einen, der vorgestreckt hat.</li>
 *   <li><b>Differenz</b> – Gezahlt minus Anteil an den bereits bezahlten Beträgen: positiv = bekommt Geld zurück,
 *       negativ = zahlt in die Gruppe. Die Summe über alle Personen ist 0, daraus entsteht die Ausgleichsliste.</li>
 *   <li><b>Sparziel</b> – was die Person insgesamt noch aufbringen muss: das Offene plus ein noch auszugleichender
 *       Betrag. Bereits Gezahltes muss nicht mehr gespart werden; Grundlage des Sparvorschlags ({@code savings}).</li>
 * </ul>
 */
public final class CostSplitCalculator {
    private CostSplitCalculator() {
    }

    /**
     * Eine Person der Reise mit ihren Summen in Reiserwährung. {@code savingsTarget} ist das Sparziel (was noch
     * aufzubringen ist), {@code savingsRate} die Monatsrate dazu – leer ohne Reisebeginn als Frist.
     */
    public record Person(UUID userId, BigDecimal share, BigDecimal paid, BigDecimal open, BigDecimal difference,
                         BigDecimal savingsTarget, BigDecimal savingsRate) {
    }

    /** Alle Personen in der Reihenfolge der Teilnehmer (Zahler außerhalb der Teilnehmerliste am Ende) und der Ausgleich. */
    public record Result(List<Person> persons, List<SettlementPlanner.Transfer> transfers) {
    }

    /**
     * @param costs            alle Kostenbeiträge der Reise
     * @param participants     Teilnehmer der Reise in ihrer Reihenfolge – sie tragen bei gleichmäßiger Verteilung
     * @param today            Bezugstag für den Sparvorschlag
     * @param savingsDeadline  Frist für den Sparvorschlag (Reisebeginn); leer ohne Vorschlag-Rate
     */
    public static Result calculate(List<SplitCost> costs, List<UUID> participants, LocalDate today,
                                   LocalDate savingsDeadline) {
        List<UUID> users = new ArrayList<>(participants == null ? List.of() : participants);
        for (SplitCost cost : costs) {
            for (UUID payer : cost.paidBy().keySet()) {
                if (!users.contains(payer)) {
                    users.add(payer);
                }
            }
        }
        long[] share = new long[users.size()];
        long[] paidShare = new long[users.size()];
        long[] paid = new long[users.size()];
        for (SplitCost cost : costs) {
            CostDistribution.Weights weights = weightsOf(cost, participants, users);
            if (weights.isEmpty()) {
                continue; // niemand trägt – etwa eine Reise ohne Teilnehmer
            }
            List<Money> totalParts = Money.of(cost.totalInTripCurrency()).allocate(weights.values());
            List<Money> paidParts = Money.of(cost.paidInTripCurrency()).allocate(weights.values());
            for (int i = 0; i < weights.users().size(); i++) {
                int index = users.indexOf(weights.users().get(i));
                share[index] += totalParts.get(i).cents();
                paidShare[index] += paidParts.get(i).cents();
            }
            for (Map.Entry<UUID, BigDecimal> entry : cost.paidBy().entrySet()) {
                paid[users.indexOf(entry.getKey())] += Money.of(entry.getValue()).cents();
            }
        }
        Map<UUID, BigDecimal> differences = new LinkedHashMap<>();
        List<Person> persons = new ArrayList<>(users.size());
        for (int i = 0; i < users.size(); i++) {
            long open = share[i] - paidShare[i];
            long difference = paid[i] - paidShare[i];
            differences.put(users.get(i), Money.ofCents(difference).toBigDecimal());
            // Sparziel: das Offene plus ein noch auszugleichender Betrag – wer weniger gezahlt hat als ihr Anteil am
            // bereits Bezahlten, schuldet die Gruppe den Unterschied. Zurückliegendes muss niemand sparen.
            long remaining = paid[i] >= paidShare[i] ? open : share[i] - paid[i];
            BigDecimal target = Money.ofCents(Math.max(remaining, 0)).toBigDecimal();
            persons.add(new Person(users.get(i), Money.ofCents(share[i]).toBigDecimal(), Money.ofCents(paid[i]).toBigDecimal(),
                    Money.ofCents(open).toBigDecimal(), Money.ofCents(difference).toBigDecimal(), target,
                    savingsRate(target, today, savingsDeadline)));
        }
        return new Result(List.copyOf(persons), SettlementPlanner.plan(differences));
    }

    /** Anteile in Personen-Reihenfolge; trägt laut Anteilen niemand mehr (alle entfernt), teilen die Teilnehmer gleich. */
    private static CostDistribution.Weights weightsOf(SplitCost cost, List<UUID> participants, List<UUID> users) {
        CostDistribution.Weights weights = cost.distribution().weightsFor(participants);
        if (weights.isEmpty() && cost.distribution().mode() == SplitMode.SHARES
                && participants != null && !participants.isEmpty()) {
            weights = CostDistribution.EQUAL.weightsFor(participants);
        }
        return weights;
    }

    /**
     * Monatsrate für den Sparvorschlag – dieselbe Regel wie im Modul {@code savings}: Rest / volle Monate bis zur
     * Frist; bei ≤ 1 Monat oder abgelaufener Frist der ganze Rest. Ohne Frist kein Vorschlag.
     */
    static BigDecimal savingsRate(BigDecimal target, LocalDate today, LocalDate deadline) {
        if (deadline == null || target == null || target.signum() <= 0) {
            return deadline == null ? null : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        LocalDate from = Objects.requireNonNull(today, "today").withDayOfMonth(1); // „heute“ kommt aus der Clock (#80)
        long months = ChronoUnit.MONTHS.between(from, deadline.withDayOfMonth(1));
        if (months <= 0) {
            return target.setScale(2, RoundingMode.HALF_UP);
        }
        return target.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
    }
}
