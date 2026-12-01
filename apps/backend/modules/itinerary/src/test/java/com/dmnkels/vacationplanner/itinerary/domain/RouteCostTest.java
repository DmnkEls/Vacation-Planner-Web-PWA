package com.dmnkels.vacationplanner.itinerary.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteCostTest {

    @Test
    void withoutAmountThereAreNoCosts() {
        assertThat(RouteCost.of(null, "EUR", null)).isNull();
        assertThat(RouteCost.of(null, null, null)).isNull();
    }

    @Test
    void amountsMustBePositiveAndRoundedToCents() {
        assertThatThrownBy(() -> RouteCost.of(BigDecimal.ZERO, "EUR", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Die Kosten müssen größer als 0 sein.");
        assertThatThrownBy(() -> RouteCost.of(new BigDecimal("-1"), "EUR", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RouteCost.of(new BigDecimal("10"), "USD", BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Der Kurs muss größer als 0 sein.");

        assertThat(RouteCost.of(new BigDecimal("12.345"), "EUR", null).amount()).isEqualByComparingTo("12.35");
    }

    @Test
    void costsInTripCurrencyGetRateOne() {
        RouteCost cost = RouteCost.of(new BigDecimal("59.90"), "eur", null).inTripCurrency("EUR");

        assertThat(cost.currency()).isEqualTo("EUR");
        assertThat(cost.exchangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(cost.amountInTripCurrency()).isEqualByComparingTo("59.90");
    }

    @Test
    void missingCurrencyMeansTripCurrency() {
        RouteCost cost = RouteCost.of(new BigDecimal("59.90"), "  ", null).inTripCurrency("NOK");

        assertThat(cost.currency()).isEqualTo("NOK");
        assertThat(cost.amountInTripCurrency()).isEqualByComparingTo("59.90");
    }

    @Test
    void foreignCurrencyNeedsARate() {
        assertThatThrownBy(() -> RouteCost.of(new BigDecimal("1290"), "NOK", null).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Für Kosten in NOK fehlt der Kurs: 1 NOK = ? EUR.");

        RouteCost cost = RouteCost.of(new BigDecimal("1290"), "nok", new BigDecimal("0.085")).inTripCurrency("EUR");

        assertThat(cost.currency()).isEqualTo("NOK");
        assertThat(cost.exchangeRate()).isEqualByComparingTo("0.085");
        assertThat(cost.amountInTripCurrency()).isEqualByComparingTo("109.65");
    }

    @Test
    void currencyInTripCurrencyMayNotCarryAForeignRate() {
        assertThatThrownBy(() -> RouteCost.of(new BigDecimal("10"), "EUR", new BigDecimal("1.1")).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs 1");
    }

    @Test
    void currencyCodesAreValidated() {
        assertThatThrownBy(() -> RouteCost.of(new BigDecimal("10"), "EURO", null).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Währung als ISO-4217-Code angeben, z. B. EUR.");
        assertThatThrownBy(() -> RouteCost.of(new BigDecimal("10"), "USD", BigDecimal.ONE).inTripCurrency(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Die Reiserwährung der Reise fehlt.");
    }
}
