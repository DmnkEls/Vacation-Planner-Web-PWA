package com.dmnkels.vacationplanner.savings.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class SavingsPlanCalculatorTest {

    @Test
    void splitsTargetEvenlyOverRemainingMonths() {
        // 1200 EUR, 12 volle Monate bis Deadline (Jan 2026 -> Jan 2027)
        BigDecimal rate = SavingsPlanCalculator.monthlyRateFor(
                new BigDecimal("1200.00"),
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2026, 1, 1));
        assertThat(rate).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    void fullRemainingWhenDeadlineImminent() {
        BigDecimal rate = SavingsPlanCalculator.monthlyRateFor(
                new BigDecimal("500.00"),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 20));
        // < 1 Monat → gesamte Summe
        assertThat(rate).isEqualByComparingTo(new BigDecimal("500.00"));
    }

    @Test
    void recalculateConsidersAlreadySaved() {
        BigDecimal rate = SavingsPlanCalculator.recalculate(
                new BigDecimal("1000.00"), new BigDecimal("400.00"),
                LocalDate.of(2027, 1, 1), LocalDate.of(2026, 1, 1));
        // 600 verbleibend / 12 Monate = 50
        assertThat(rate).isEqualByComparingTo(new BigDecimal("50.00"));
    }

    @Test
    void zeroRateWhenAlreadyReached() {
        BigDecimal rate = SavingsPlanCalculator.recalculate(
                new BigDecimal("1000.00"), new BigDecimal("1000.00"),
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 1, 1));
        assertThat(rate).isEqualByComparingTo(BigDecimal.ZERO.setScale(2));
    }
}
