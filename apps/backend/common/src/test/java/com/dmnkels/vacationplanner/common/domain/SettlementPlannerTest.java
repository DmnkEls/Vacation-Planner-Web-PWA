package com.dmnkels.vacationplanner.common.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SettlementPlannerTest {

    private static UUID id(int n) {
        return new UUID(0, n);
    }

    @Test
    void nothingToSettleWhenAllBalancesAreZeroOrEmpty() {
        assertThat(SettlementPlanner.plan(Map.of())).isEmpty();
        assertThat(SettlementPlanner.plan(Map.of(id(1), BigDecimal.ZERO, id(2), new BigDecimal("0.00")))).isEmpty();
    }

    @Test
    void oneDebtorPaysOneCreditor() {
        Map<UUID, BigDecimal> balances = Map.of(id(1), new BigDecimal("25.50"), id(2), new BigDecimal("-25.50"));

        List<SettlementPlanner.Transfer> plan = SettlementPlanner.plan(balances);

        assertThat(plan).hasSize(1);
        assertThat(plan.get(0).from()).isEqualTo(id(2));
        assertThat(plan.get(0).to()).isEqualTo(id(1));
        assertThat(plan.get(0).amount()).isEqualByComparingTo("25.50");
    }

    @Test
    void largestDebtorPaysLargestCreditorFirst() {
        Map<UUID, BigDecimal> balances = new LinkedHashMap<>();
        balances.put(id(1), new BigDecimal("70.00"));
        balances.put(id(2), new BigDecimal("30.00"));
        balances.put(id(3), new BigDecimal("-60.00"));
        balances.put(id(4), new BigDecimal("-40.00"));

        List<SettlementPlanner.Transfer> plan = SettlementPlanner.plan(balances);

        assertThat(plan.get(0).from()).isEqualTo(id(3));
        assertThat(plan.get(0).to()).isEqualTo(id(1));
        assertThat(plan.get(0).amount()).isEqualByComparingTo("60.00");
        assertThat(SettlementPlanner.settles(plan, balances)).isTrue();
    }

    @Test
    void equalAmountsGiveTheSameResultRegardlessOfInputOrder() {
        Map<UUID, BigDecimal> forward = new LinkedHashMap<>();
        forward.put(id(1), new BigDecimal("10.00"));
        forward.put(id(2), new BigDecimal("10.00"));
        forward.put(id(3), new BigDecimal("-10.00"));
        forward.put(id(4), new BigDecimal("-10.00"));
        Map<UUID, BigDecimal> backward = new LinkedHashMap<>();
        backward.put(id(4), new BigDecimal("-10.00"));
        backward.put(id(3), new BigDecimal("-10.00"));
        backward.put(id(2), new BigDecimal("10.00"));
        backward.put(id(1), new BigDecimal("10.00"));

        assertThat(SettlementPlanner.plan(backward)).isEqualTo(SettlementPlanner.plan(forward));
    }

    @Test
    void randomBalancesAreAlwaysSettledWithAtMostNMinusOneTransfers() {
        Random random = new Random(42);
        for (int round = 0; round < 200; round++) {
            int people = 2 + random.nextInt(7);
            Map<UUID, BigDecimal> balances = new LinkedHashMap<>();
            long sum = 0;
            for (int p = 1; p < people; p++) {
                long cents = random.nextInt(200_001) - 100_000;
                balances.put(id(p), BigDecimal.valueOf(cents, 2));
                sum += cents;
            }
            balances.put(id(people), BigDecimal.valueOf(-sum, 2));

            List<SettlementPlanner.Transfer> plan = SettlementPlanner.plan(balances);

            assertThat(SettlementPlanner.settles(plan, balances)).as("Runde %d", round).isTrue();
            assertThat(plan).as("Runde %d", round).hasSizeLessThanOrEqualTo(people - 1);
            assertThat(plan).allSatisfy(t -> assertThat(t.amount()).isPositive());
        }
    }

    @Test
    void settlesDetectsAnIncompletePlan() {
        Map<UUID, BigDecimal> balances = Map.of(id(1), new BigDecimal("10.00"), id(2), new BigDecimal("-10.00"));
        List<SettlementPlanner.Transfer> half = List.of(new SettlementPlanner.Transfer(id(2), id(1), new BigDecimal("5.00")));
        assertThat(SettlementPlanner.settles(half, balances)).isFalse();
    }
}
