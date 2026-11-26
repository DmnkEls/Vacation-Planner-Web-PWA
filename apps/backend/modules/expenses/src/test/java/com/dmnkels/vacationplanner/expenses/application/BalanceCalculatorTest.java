package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.expenses.domain.BalanceCalculator;
import com.dmnkels.vacationplanner.expenses.domain.Expense;
import com.dmnkels.vacationplanner.expenses.domain.Transfer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BalanceCalculatorTest {

    private static Expense expense(UUID payer, String amount, UUID... participants) {
        return new Expense(UUID.randomUUID(), UUID.randomUUID(), payer, new BigDecimal(amount), "x",
                LocalDate.now(), List.of(participants));
    }

    private static BigDecimal sum(Map<UUID, BigDecimal> balances) {
        return balances.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void splitsEvenlyAndCreditedPayer() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();

        Map<UUID, BigDecimal> balances = BalanceCalculator.balances(List.of(expense(a, "90.00", a, b, c)));

        // a zahlte 90, jeder (auch a) schuldet 30 → a: +90-30=+60, b: -30, c: -30
        assertThat(balances.get(a)).isEqualByComparingTo(new BigDecimal("60.00"));
        assertThat(balances.get(b)).isEqualByComparingTo(new BigDecimal("-30.00"));
        assertThat(balances.get(c)).isEqualByComparingTo(new BigDecimal("-30.00"));
    }

    @Test
    void noCentIsLostWhenSplittingByThree() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();

        Map<UUID, BigDecimal> balances = BalanceCalculator.balances(List.of(expense(a, "100.00", a, b, c)));

        // 100,00 / 3 = 33,33 + 33,33 + 33,34 → Salden summieren sich exakt auf 0
        assertThat(sum(balances)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void balancesSumToZeroAcrossManyAwkwardExpenses() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();

        Map<UUID, BigDecimal> balances = BalanceCalculator.balances(List.of(
                expense(a, "0.01", a, b),
                expense(b, "10.00", a, b, c),
                expense(c, "99.99", a, b, c, d),
                expense(d, "7.77", b, c, d)));

        assertThat(sum(balances)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void expenseWithoutParticipantsIsPaidByThePayerAlone() {
        UUID a = UUID.randomUUID();
        Expense e = new Expense(UUID.randomUUID(), UUID.randomUUID(), a, new BigDecimal("12.50"), "x",
                LocalDate.now(), List.of());

        assertThat(BalanceCalculator.balances(List.of(e)).get(a)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void settlementsClearAllBalances() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        Map<UUID, BigDecimal> balances = BalanceCalculator.balances(List.of(
                expense(a, "90.00", a, b, c),
                expense(b, "30.00", a, b, c)));

        List<Transfer> transfers = BalanceCalculator.settlements(balances);

        assertThat(transfers.size()).isLessThanOrEqualTo(2);
        // nach Anwendung der Überweisungen ist jeder Saldo ausgeglichen
        Map<UUID, BigDecimal> after = new java.util.HashMap<>(balances);
        for (Transfer t : transfers) {
            after.merge(t.from(), t.amount(), BigDecimal::add);
            after.merge(t.to(), t.amount().negate(), BigDecimal::add);
        }
        after.values().forEach(v -> assertThat(v).isEqualByComparingTo(BigDecimal.ZERO));
    }
}
