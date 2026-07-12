package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.expenses.domain.BalanceCalculator;
import com.dmnkels.vacationplanner.expenses.domain.Expense;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BalanceCalculatorTest {

    @Test
    void splitsEvenlyAndCreditedPayer() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        Expense dinner = new Expense(UUID.randomUUID(), UUID.randomUUID(), a,
                new BigDecimal("90.00"), "Dinner", java.time.LocalDate.now(), List.of(a, b, c));

        Map<UUID, BigDecimal> balances = BalanceCalculator.balances(List.of(dinner));

        // a zahlte 90, jeder (auch a) schuldet 30 → a: +90-30=+60, b: -30, c: -30
        assertThat(balances.get(a)).isEqualByComparingTo(new BigDecimal("60.00"));
        assertThat(balances.get(b)).isEqualByComparingTo(new BigDecimal("-30.00"));
        assertThat(balances.get(c)).isEqualByComparingTo(new BigDecimal("-30.00"));
    }
}
