package com.dmnkels.vacationplanner.common.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    @Test
    void convertsToAndFromDecimalsAndRoundsHalfUp() {
        assertThat(Money.of(new BigDecimal("12.34")).cents()).isEqualTo(1234);
        assertThat(Money.of(new BigDecimal("0.005")).cents()).isEqualTo(1);
        assertThat(Money.of(new BigDecimal("-0.005")).cents()).isEqualTo(-1);
        assertThat(Money.ofCents(-1999).toBigDecimal()).isEqualByComparingTo("-19.99");
        assertThat(Money.ofCents(5).toString()).isEqualTo("0.05");
    }

    @Test
    void addsAndSubtractsExactly() {
        Money a = Money.of(new BigDecimal("0.10"));
        Money b = Money.of(new BigDecimal("0.20"));
        assertThat(a.plus(b)).isEqualTo(Money.of(new BigDecimal("0.30"))); // anders als bei double
        assertThat(a.minus(b).isNegative()).isTrue();
        assertThat(b.negate()).isEqualTo(Money.ofCents(-20));
    }

    @Test
    void allocateNeverLosesACent() {
        var parts = Money.ofCents(10_000).allocate(3);
        assertThat(parts).containsExactly(Money.ofCents(3334), Money.ofCents(3333), Money.ofCents(3333));
        assertThat(parts.stream().mapToLong(Money::cents).sum()).isEqualTo(10_000);
    }

    @Test
    void allocateHandlesNegativeAmountsAndSingleParts() {
        var parts = Money.ofCents(-100).allocate(3);
        assertThat(parts.stream().mapToLong(Money::cents).sum()).isEqualTo(-100);
        assertThat(parts).containsExactly(Money.ofCents(-34), Money.ofCents(-33), Money.ofCents(-33));
        assertThat(Money.ofCents(7).allocate(1)).containsExactly(Money.ofCents(7));
    }

    @Test
    void allocatesByWeightsWithoutLosingACent() {
        var parts = Money.ofCents(10_000).allocate(java.util.List.of(2, 1, 1));
        assertThat(parts).containsExactly(Money.ofCents(5_000), Money.ofCents(2_500), Money.ofCents(2_500));
        // 100 Cent auf 1 : 1 : 1 – der erste Teil trägt den Rest, wie allocate(3)
        assertThat(Money.ofCents(100).allocate(java.util.List.of(1, 1, 1)))
                .containsExactly(Money.ofCents(34), Money.ofCents(33), Money.ofCents(33));
        // Rest geht nur an Teile mit Gewicht; Gewicht 0 bleibt 0
        assertThat(Money.ofCents(101).allocate(java.util.List.of(0, 1, 1)))
                .containsExactly(Money.ofCents(0), Money.ofCents(51), Money.ofCents(50));
        assertThat(Money.ofCents(-101).allocate(java.util.List.of(1, 1, 1)))
                .containsExactly(Money.ofCents(-33), Money.ofCents(-34), Money.ofCents(-34));
        assertThat(Money.ofCents(7).allocate(java.util.List.of(1))).containsExactly(Money.ofCents(7));
    }

    @Test
    void rejectsInvalidInput() {
        assertThatThrownBy(() -> Money.ofCents(1).allocate(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.ofCents(1).allocate(java.util.List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.ofCents(1).allocate(java.util.List.of(0, 0))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.ofCents(1).allocate(java.util.List.of(1, -1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.of(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.ofCents(Long.MAX_VALUE).plus(Money.ofCents(1))).isInstanceOf(ArithmeticException.class);
    }
}
