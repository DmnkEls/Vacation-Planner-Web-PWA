package com.dmnkels.vacationplanner.accommodation.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OptionPriceTest {

    @Test
    void perNightPriceIsMultipliedByNights() {
        OptionPrice price = eur(new BigDecimal("89.99"), PriceUnit.PER_NIGHT, 3);
        assertThat(price.perNight()).isEqualByComparingTo("89.99");
        assertThat(price.total()).isEqualByComparingTo("269.97");
    }

    @Test
    void totalPriceIsDividedByNightsAndRoundedCommercially() {
        OptionPrice price = eur(new BigDecimal("100"), PriceUnit.TOTAL, 3);
        assertThat(price.perNight()).isEqualByComparingTo("33.33");
        assertThat(price.total()).isEqualByComparingTo("100");
    }

    @Test
    void withoutNightsOnlyTheGivenAmountIsKnown() {
        OptionPrice price = eur(new BigDecimal("120"), PriceUnit.PER_NIGHT, null);
        assertThat(price.perNight()).isEqualByComparingTo("120");
        assertThat(price.total()).isNull();
        assertThat(price.totalInTripCurrency()).isNull();
    }

    @Test
    void foreignCurrencyIsConvertedWithTheRecordedRate() {
        OptionPrice price = OptionPrice.of(new BigDecimal("4500"), PriceUnit.TOTAL, 3, "nok",
                new BigDecimal("0.085")).inTripCurrency("EUR");
        assertThat(price.currency()).isEqualTo("NOK");
        assertThat(price.exchangeRate()).isEqualByComparingTo("0.085");
        assertThat(price.total()).isEqualByComparingTo("4500");
        assertThat(price.perNight()).isEqualByComparingTo("1500");
        assertThat(price.totalInTripCurrency()).isEqualByComparingTo("382.50");
        assertThat(price.perNightInTripCurrency()).isEqualByComparingTo("127.50");
    }

    @Test
    void missingCurrencyMeansTripCurrencyWithRateOne() {
        OptionPrice price = OptionPrice.of(new BigDecimal("120"), null, 3, null, null).inTripCurrency("CHF");
        assertThat(price.unit()).isEqualTo(PriceUnit.TOTAL);
        assertThat(price.currency()).isEqualTo("CHF");
        assertThat(price.exchangeRate()).isEqualByComparingTo("1");
    }

    @Test
    void foreignCurrencyNeedsARecordedRate() {
        assertThatThrownBy(() -> OptionPrice.of(BigDecimal.TEN, null, null, "USD", null).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs");
    }

    @Test
    void rateMustFitTheCurrency() {
        assertThatThrownBy(() -> OptionPrice.of(BigDecimal.TEN, null, null, "EUR", new BigDecimal("0.9"))
                .inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OptionPrice.of(BigDecimal.TEN, null, null, "Euro", null).inTripCurrency("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ISO-4217");
    }

    @Test
    void amountNightsAndRateAreValidated() {
        assertThatThrownBy(() -> OptionPrice.of(BigDecimal.ZERO, null, null, "EUR", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("größer als 0");
        assertThatThrownBy(() -> OptionPrice.of(BigDecimal.TEN, null, 0, "EUR", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("zwischen 1 und 365");
        assertThatThrownBy(() -> OptionPrice.of(BigDecimal.TEN, null, null, "USD", BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs");
    }

    @Test
    void withoutAmountThePriceStaysEmpty() {
        OptionPrice price = OptionPrice.of(null, null, 3, null, null).inTripCurrency("EUR");
        assertThat(price.amount()).isNull();
        assertThat(price.perNight()).isNull();
        assertThat(price.totalInTripCurrency()).isNull();
        assertThat(price.currency()).isEqualTo("EUR");
    }

    private static OptionPrice eur(BigDecimal amount, PriceUnit unit, Integer nights) {
        return OptionPrice.of(amount, unit, nights, "EUR", null).inTripCurrency("EUR");
    }
}
