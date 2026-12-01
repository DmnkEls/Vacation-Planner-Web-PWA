package com.dmnkels.vacationplanner.activities.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Kosten einer Aktivität in der erfassten Währung, mit dem erfassten Kurs zur Reiserwährung.
 * Fehlt die Währung, gilt die Reiserwährung (Kurs 1); eine Fremdwährung braucht den Kurs.
 */
public record ActivityCost(BigDecimal amount, String currency, BigDecimal exchangeRate) {

    private static final BigDecimal ONE = BigDecimal.ONE;

    public static ActivityCost of(BigDecimal amount, String currency, BigDecimal exchangeRate) {
        if (amount != null) {
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException("Die Kosten müssen größer als 0 sein.");
            }
            amount = amount.setScale(2, RoundingMode.HALF_UP);
        }
        if (exchangeRate != null && exchangeRate.signum() <= 0) {
            throw new IllegalArgumentException("Der Kurs muss größer als 0 sein.");
        }
        return new ActivityCost(amount, currency, exchangeRate);
    }

    /** Bindet die Kosten an die Reiserwährung: Währung „EUR“-Form, Kurs 1 bei Reiserwährung. */
    public ActivityCost inTripCurrency(String tripCurrency) {
        if (tripCurrency == null || tripCurrency.isBlank()) {
            throw new IllegalArgumentException("Die Reiserwährung der Reise fehlt.");
        }
        String c = currency == null || currency.isBlank() ? tripCurrency : currency.trim().toUpperCase(Locale.ROOT);
        if (!c.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Währung als ISO-4217-Code angeben, z. B. EUR.");
        }
        BigDecimal rate = exchangeRate;
        if (c.equals(tripCurrency)) {
            if (rate != null && rate.compareTo(ONE) != 0) {
                throw new IllegalArgumentException("Kosten in Reiserwährung haben den Kurs 1 – ein abweichender Kurs passt nicht dazu.");
            }
            rate = ONE;
        } else if (rate == null) {
            throw new IllegalArgumentException("Für Kosten in " + c + " fehlt der Kurs: 1 " + c + " = ? " + tripCurrency + ".");
        }
        return new ActivityCost(amount, c, rate);
    }

    public boolean isEmpty() {
        return amount == null;
    }

    /** Betrag in Reiserwährung; leer, wenn kein Betrag erfasst ist. */
    public BigDecimal inTripCurrencyAmount() {
        return amount == null || exchangeRate == null ? amount
                : amount.multiply(exchangeRate).setScale(2, RoundingMode.HALF_UP);
    }
}
