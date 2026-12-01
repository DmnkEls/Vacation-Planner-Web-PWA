package com.dmnkels.vacationplanner.budget.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CostAmountTest {

    @Test
    void fehlendeWaehrungIstReisewaehrungMitKursEins() {
        CostAmount amount = new CostAmount(new BigDecimal("1200"), new BigDecimal("980"), null, null).inTripCurrency("EUR");

        assertThat(amount.currency()).isEqualTo("EUR");
        assertThat(amount.exchangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(amount.estimate()).isEqualByComparingTo("1200.00");
        assertThat(amount.actual()).isEqualByComparingTo("980.00");
    }

    @Test
    void kleinGeschriebeneWaehrungWirdNormalisiert() {
        CostAmount amount = new CostAmount(new BigDecimal("100"), null, "usd", BigDecimal.ONE).inTripCurrency("USD");

        assertThat(amount.currency()).isEqualTo("USD");
        assertThat(amount.exchangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(amount.toTripCurrency(new BigDecimal("100"))).isEqualByComparingTo("100.00");
    }

    @Test
    void fremdwaehrungBehaeltDenErfasstenKurs() {
        CostAmount amount = new CostAmount(new BigDecimal("100"), null, "USD", new BigDecimal("0.92")).inTripCurrency("EUR");

        assertThat(amount.currency()).isEqualTo("USD");
        assertThat(amount.toTripCurrency(new BigDecimal("100"))).isEqualByComparingTo("92.00");
        assertThat(amount.estimateInTripCurrency()).isEqualByComparingTo("92.00");
    }

    @Test
    void fremdwaehrungOhneKursWirdAbgelehnt() {
        assertThatThrownBy(() -> new CostAmount(new BigDecimal("100"), null, "USD", null).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fehlt der Kurs");
    }

    @Test
    void reisewaehrungMitAbweichendemKursWirdAbgelehnt() {
        assertThatThrownBy(() -> new CostAmount(new BigDecimal("100"), null, "EUR", new BigDecimal("0.5")).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs 1");
    }

    @Test
    void fehlendeReisewaehrungWirdAbgelehnt() {
        assertThatThrownBy(() -> new CostAmount(new BigDecimal("100"), null, null, null).inTripCurrency(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Reiserwährung");
    }

    @Test
    void ungueltigeBetraegeWerdenAbgelehnt() {
        assertThatThrownBy(() -> new CostAmount(BigDecimal.ZERO, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CostAmount(null, new BigDecimal("-1"), null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CostAmount(null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("geschätzten oder einen gebuchten Betrag");
        assertThatThrownBy(() -> new CostAmount(new BigDecimal("10"), null, "USD", BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs muss größer als 0");
    }

    @Test
    void betraegeWerdenAufCentGerundet() {
        CostAmount amount = new CostAmount(new BigDecimal("10.005"), new BigDecimal("19.994"), null, null);

        assertThat(amount.estimate()).isEqualByComparingTo("10.01");
        assertThat(amount.actual()).isEqualByComparingTo("19.99");
        assertThat(amount.isBooked()).isTrue();
    }
}
