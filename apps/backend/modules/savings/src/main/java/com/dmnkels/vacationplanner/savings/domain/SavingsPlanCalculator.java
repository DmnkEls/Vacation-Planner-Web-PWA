package com.dmnkels.vacationplanner.savings.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Berechnet die monatliche Rate: Zielbetrag / verbleibende volle Monate bis Deadline.
 * Bei ≤ 1 Monat bzw. schon abgelaufen wird der gesamte Restbetrag fällig.
 *
 * <p>Die Rate wird bei Plan-Erstellung festgeschrieben (für stabile Planung);
 * eine spätere Neuberechnung nach Teil-Einzahlungen ist per {@link #recalculate}
 * möglich (M4 noch nicht vom UI getriggert).
 */
public final class SavingsPlanCalculator {

    private SavingsPlanCalculator() {
    }

    /** Monatsrate für einen neuen Plan (saved = 0). */
    public static BigDecimal monthlyRateFor(BigDecimal targetAmount, LocalDate deadline, LocalDate today) {
        return recalculate(targetAmount, BigDecimal.ZERO, deadline, today);
    }

    /** Monatsrate neu berechnen, ausgehend vom schon gesparten Betrag. */
    public static BigDecimal recalculate(BigDecimal targetAmount, BigDecimal saved,
                                         LocalDate deadline, LocalDate today) {
        BigDecimal remaining = targetAmount.subtract(saved == null ? BigDecimal.ZERO : saved);
        if (remaining.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        long months = ChronoUnit.MONTHS.between(today.withDayOfMonth(1), deadline.withDayOfMonth(1));
        if (months <= 0) {
            return remaining.setScale(2, RoundingMode.HALF_UP);
        }
        return remaining.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
    }
}
