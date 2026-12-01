package com.dmnkels.vacationplanner.costsplit.domain;

import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.SettlementPlanner;
import com.dmnkels.vacationplanner.common.domain.SplitCost;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Rechenregeln der Kostenverteilung (#27): Cent genau, Summe der Differenzen 0, Ausgleich deckt alle Quellen. */
class CostSplitCalculatorTest {
    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BEN = UUID.randomUUID();
    private static final UUID CARLA = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    @Test
    void equalSplitAttributesSharePaidOpenAndDifferencePerPerson() {
        // Hotel 1.200, Anna hat 600 angezahlt; alle drei tragen gleich
        SplitCost hotel = new SplitCost(UUID.randomUUID(), "BUDGET", "Hotel", bd("1200"), bd("600"),
                Map.of(ANNA, bd("600")), CostDistribution.EQUAL);

        var result = CostSplitCalculator.calculate(List.of(hotel), List.of(ANNA, BEN, CARLA), TODAY, null);

        assertThat(result.persons()).extracting(CostSplitCalculator.Person::userId)
                .containsExactly(ANNA, BEN, CARLA);
        var anna = result.persons().get(0);
        assertThat(anna.share()).isEqualByComparingTo("400");
        assertThat(anna.paid()).isEqualByComparingTo("600");
        assertThat(anna.open()).isEqualByComparingTo("200");
        // Anna hat 600 gezahlt, ihr Anteil am Bezahlten sind 200 – 400 hat sie für Ben und Carla vorgestreckt
        assertThat(anna.difference()).isEqualByComparingTo("400");
        var ben = result.persons().get(1);
        assertThat(ben.paid()).isEqualByComparingTo("0");
        assertThat(ben.open()).isEqualByComparingTo("200");
        assertThat(ben.difference()).isEqualByComparingTo("-200");
        // Sparziel: Anna muss nur ihren offenen Anteil zahlen (200), Ben den offenen Anteil plus den Ausgleich (400)
        assertThat(anna.savingsTarget()).isEqualByComparingTo("200");
        assertThat(ben.savingsTarget()).isEqualByComparingTo("400");
        assertThat(result.persons().stream().map(CostSplitCalculator.Person::difference).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("0");
        assertThat(result.transfers()).hasSize(2).allSatisfy(t -> assertThat(t.to()).isEqualTo(ANNA));
        assertThat(result.transfers()).extracting(SettlementPlanner.Transfer::from, SettlementPlanner.Transfer::amount)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(BEN, bd("200.00")), org.assertj.core.groups.Tuple.tuple(CARLA, bd("200.00")));

    }

    @Test
    void sharesSplitByWeightsAndKeepsEveryCent() {
        // Doppelzimmer 2 : 1 : 1, 100,00 – der erste Teil trägt den Rest-Cent
        SplitCost room = new SplitCost(UUID.randomUUID(), "BUDGET", "Zimmer", bd("100"), bd("100"),
                Map.of(ANNA, bd("100")), new CostDistribution(com.dmnkels.vacationplanner.common.domain.SplitMode.SHARES,
                Map.of(ANNA, 2, BEN, 1, CARLA, 1)));

        var result = CostSplitCalculator.calculate(List.of(room), List.of(ANNA, BEN, CARLA), TODAY, null);

        assertThat(result.persons()).extracting(CostSplitCalculator.Person::share)
                .containsExactly(bd("50.00"), bd("25.00"), bd("25.00"));
        assertThat(result.persons()).extracting(CostSplitCalculator.Person::difference)
                .containsExactly(bd("50.00"), bd("-25.00"), bd("-25.00"));
        // Ausgleich: Ben und Carla zahlen Anna je 25 – die Überweisungen gleichen die Differenzen exakt aus
        assertThat(result.transfers()).extracting(SettlementPlanner.Transfer::from, SettlementPlanner.Transfer::amount)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(BEN, bd("25.00")), org.assertj.core.groups.Tuple.tuple(CARLA, bd("25.00")));
        assertThat(SettlementPlanner.settles(result.transfers(), differences(result))).isTrue();
    }

    @Test
    void combinesBudgetItemsAndExpensesIntoOneSettlement() {
        // Ausgabe 90 von Ben für alle drei (30 je), Position 300 voll von Carla bezahlt (100 je):
        // jeder trägt 130; Anna hat nichts gezahlt (−130), Ben 90 (−40), Carla 300 (+170)
        SplitCost expense = new SplitCost(UUID.randomUUID(), "EXPENSE", "Essen", bd("90"), bd("90"), Map.of(BEN, bd("90")),
                CostDistribution.shares(Map.of(ANNA, 1, BEN, 1, CARLA, 1)));
        SplitCost item = new SplitCost(UUID.randomUUID(), "BUDGET", "Hotel", bd("300"), bd("300"), Map.of(CARLA, bd("300")),
                CostDistribution.EQUAL);

        var result = CostSplitCalculator.calculate(List.of(expense, item), List.of(ANNA, BEN, CARLA), TODAY, null);

        assertThat(result.persons()).extracting(CostSplitCalculator.Person::difference)
                .containsExactly(bd("-130.00"), bd("-40.00"), bd("170.00"));
        // eine gemeinsame Liste über beide Quellen: Anna und Ben zahlen an Carla – nicht zwei Listen je Quelle
        assertThat(result.transfers()).extracting(SettlementPlanner.Transfer::from, SettlementPlanner.Transfer::to, SettlementPlanner.Transfer::amount)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(ANNA, CARLA, bd("130.00")),
                        org.assertj.core.groups.Tuple.tuple(BEN, CARLA, bd("40.00")));
        assertThat(SettlementPlanner.settles(result.transfers(), differences(result))).isTrue();
    }

    @Test
    void removedParticipantsStillGetTheirMoneyBackButCarryNothing() {
        // Daniel ist nicht mehr Teilnehmer, hat aber 100 vorgestreckt
        UUID daniel = UUID.randomUUID();
        SplitCost item = new SplitCost(UUID.randomUUID(), "BUDGET", "Hotel", bd("300"), bd("100"), Map.of(daniel, bd("100")),
                CostDistribution.EQUAL);

        var result = CostSplitCalculator.calculate(List.of(item), List.of(ANNA, BEN, CARLA), TODAY, null);

        assertThat(result.persons()).extracting(CostSplitCalculator.Person::userId).containsExactly(ANNA, BEN, CARLA, daniel);
        var d = result.persons().get(3);
        assertThat(d.share()).isEqualByComparingTo("0");
        assertThat(d.paid()).isEqualByComparingTo("100");
        assertThat(d.difference()).isEqualByComparingTo("100");
        assertThat(result.persons().get(0).difference()).isEqualByComparingTo("-33.34");
        assertThat(result.persons().get(1).difference()).isEqualByComparingTo("-33.33");
        assertThat(result.persons().get(2).difference()).isEqualByComparingTo("-33.33");
    }

    @Test
    void sharesWithoutAnyCurrentParticipantFallBackToEqual() {
        UUID gone = UUID.randomUUID();
        SplitCost item = new SplitCost(UUID.randomUUID(), "BUDGET", "Hotel", bd("100"), bd("0"), Map.of(),
                CostDistribution.shares(Map.of(gone, 3)));

        var result = CostSplitCalculator.calculate(List.of(item), List.of(ANNA, BEN), TODAY, null);

        assertThat(result.persons()).extracting(CostSplitCalculator.Person::share).containsExactly(bd("50.00"), bd("50.00"));
    }

    @Test
    void savingsProposalUsesOpenShareAndMonthsUntilTripStart() {
        SplitCost item = new SplitCost(UUID.randomUUID(), "BUDGET", "Hotel", bd("1200"), bd("0"), Map.of(), CostDistribution.EQUAL);
        // 29. Nov 2026 → Reisebeginn 1. Aug 2027: 9 volle Monate
        var result = CostSplitCalculator.calculate(List.of(item), List.of(ANNA, BEN), TODAY, LocalDate.of(2027, 8, 1));
        var anna = result.persons().get(0);
        assertThat(anna.savingsTarget()).isEqualByComparingTo("600.00");
        assertThat(anna.savingsRate()).isEqualByComparingTo("66.67");
        // ohne Reisebeginn kein Vorschlag für die Rate; Ziel bleibt der offene Anteil
        var without = CostSplitCalculator.calculate(List.of(item), List.of(ANNA, BEN), TODAY, null);
        assertThat(without.persons().get(0).savingsRate()).isNull();
        assertThat(without.persons().get(0).savingsTarget()).isEqualByComparingTo("600.00");
        // Reise beginnt im selben Monat: der ganze Rest ist fällig
        var soon = CostSplitCalculator.calculate(List.of(item), List.of(ANNA, BEN), TODAY, TODAY.plusDays(2));
        assertThat(soon.persons().get(0).savingsRate()).isEqualByComparingTo("600.00");
        // alles bezahlt: Anna (hat vorgestreckt) muss nichts mehr sparen, Ben schuldet ihr seinen Anteil – 600
        var paid = new SplitCost(UUID.randomUUID(), "BUDGET", "Hotel", bd("1200"), bd("1200"), Map.of(ANNA, bd("1200")), CostDistribution.EQUAL);
        var done = CostSplitCalculator.calculate(List.of(paid), List.of(ANNA, BEN), TODAY, LocalDate.of(2027, 8, 1));
        assertThat(done.persons().get(0).savingsTarget()).isEqualByComparingTo("0");
        assertThat(done.persons().get(0).savingsRate()).isEqualByComparingTo("0");
        assertThat(done.persons().get(1).savingsTarget()).isEqualByComparingTo("600");
        assertThat(done.persons().get(1).savingsRate()).isEqualByComparingTo("66.67");
    }

    @Test
    void nothingToSplitYieldsNoPersonsAndNoTransfers() {
        var result = CostSplitCalculator.calculate(List.of(), List.of(ANNA), TODAY, null);
        assertThat(result.persons()).hasSize(1);
        assertThat(result.persons().get(0).share()).isEqualByComparingTo("0");
        assertThat(result.transfers()).isEmpty();
    }

    private static Map<UUID, BigDecimal> differences(CostSplitCalculator.Result result) {
        Map<UUID, BigDecimal> byUser = new java.util.LinkedHashMap<>();
        result.persons().forEach(p -> byUser.put(p.userId(), p.difference()));
        return byUser;
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
