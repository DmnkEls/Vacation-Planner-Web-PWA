package com.dmnkels.vacationplanner.activities.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActivityCostTest {

    @Test
    void beträgeStehenAufZweiNachkommastellen() {
        assertThat(ActivityCost.of(new BigDecimal("12.345"), null, null).amount()).isEqualByComparingTo("12.35");
    }

    @Test
    void ohneBetragSindDieKostenLeer() {
        ActivityCost cost = ActivityCost.of(null, null, null);
        assertThat(cost.isEmpty()).isTrue();
        assertThat(cost.inTripCurrencyAmount()).isNull();
    }

    @Test
    void fehlendeWährungIstDieReisewährung() {
        ActivityCost cost = ActivityCost.of(new BigDecimal("20"), null, null).inTripCurrency("EUR");
        assertThat(cost.currency()).isEqualTo("EUR");
        assertThat(cost.exchangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(cost.inTripCurrencyAmount()).isEqualByComparingTo("20.00");
    }

    @Test
    void fremdwährungMitErfasstemKurs() {
        ActivityCost cost = ActivityCost.of(new BigDecimal("4500"), "nok", new BigDecimal("0.085")).inTripCurrency("EUR");
        assertThat(cost.currency()).isEqualTo("NOK");
        assertThat(cost.exchangeRate()).isEqualByComparingTo("0.085");
        assertThat(cost.inTripCurrencyAmount()).isEqualByComparingTo("382.50");
    }

    @Test
    void fremdwährungOhneKursWirdAbgelehnt() {
        assertThatThrownBy(() -> ActivityCost.of(BigDecimal.TEN, "NOK", null).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fehlt der Kurs");
    }

    @Test
    void reisewährungMitAbweichendemKursWirdAbgelehnt() {
        assertThatThrownBy(() -> ActivityCost.of(BigDecimal.TEN, "EUR", new BigDecimal("0.9")).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs 1");
    }

    @Test
    void ungültigerWährungscodeWirdAbgelehnt() {
        assertThatThrownBy(() -> ActivityCost.of(BigDecimal.TEN, "Euro", null).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ISO-4217");
    }

    @Test
    void fehlendeReisewährungWirdAbgelehnt() {
        assertThatThrownBy(() -> ActivityCost.of(BigDecimal.TEN, null, null).inTripCurrency(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Reiserwährung");
    }

    @Test
    void betragUndKursMüssenPositivSein() {
        assertThatThrownBy(() -> ActivityCost.of(BigDecimal.ZERO, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("größer als 0");
        assertThatThrownBy(() -> ActivityCost.of(BigDecimal.TEN, "NOK", BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs muss größer als 0");
    }
}
