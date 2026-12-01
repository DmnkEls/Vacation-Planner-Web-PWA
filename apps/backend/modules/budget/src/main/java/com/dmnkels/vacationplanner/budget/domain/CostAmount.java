package com.dmnkels.vacationplanner.budget.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Betrag einer Kostenposition in einer Währung: Soll (geschätzt) und Ist (gebucht) teilen sich Währung und Kurs.
 * Maßgeblich ist der Ist-Betrag, sobald die Position gebucht ist, sonst der Soll-Betrag. Summen und offene Beträge
 * stehen in Reiserwährung; der erfasste Kurs gilt, es wird kein Kurs nachgeladen (ADR-0015).
 */
public record CostAmount(BigDecimal estimate, BigDecimal actual, String currency, BigDecimal exchangeRate) {

    public CostAmount {
        if (estimate != null && estimate.signum() <= 0) {
            throw new IllegalArgumentException("Der geschätzte Betrag muss größer als 0 sein.");
        }
        if (actual != null && actual.signum() <= 0) {
            throw new IllegalArgumentException("Der gebuchte Betrag muss größer als 0 sein.");
        }
        if (estimate == null && actual == null) {
            throw new IllegalArgumentException("Die Position braucht einen geschätzten oder einen gebuchten Betrag.");
        }
        if (exchangeRate != null && exchangeRate.signum() <= 0) {
            throw new IllegalArgumentException("Der Kurs muss größer als 0 sein.");
        }
        estimate = inCents(estimate);
        actual = inCents(actual);
    }

    private static BigDecimal inCents(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Bringt Währung und Kurs in eine bestimmte Form: fehlt die Währung, gilt die Reiserwährung mit Kurs 1; ein
     * Betrag in Reiserwährung hat immer den Kurs 1; eine Fremdwährung braucht den erfassten Kurs.
     */
    public CostAmount inTripCurrency(String tripCurrency) {
        if (tripCurrency == null || tripCurrency.isBlank()) {
            throw new IllegalArgumentException("Die Reiserwährung der Reise fehlt.");
        }
        String code = currency == null || currency.isBlank() ? tripCurrency : currency.toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Währung als ISO-4217-Code angeben, z. B. EUR.");
        }
        if (code.equals(tripCurrency)) {
            if (exchangeRate != null && exchangeRate.compareTo(BigDecimal.ONE) != 0) {
                throw new IllegalArgumentException(
                        "Ein Betrag in Reiserwährung hat den Kurs 1 – ein abweichender Kurs passt nicht dazu.");
            }
            return new CostAmount(estimate, actual, code, BigDecimal.ONE);
        }
        if (exchangeRate == null) {
            throw new IllegalArgumentException(
                    "Für einen Betrag in " + code + " fehlt der Kurs: 1 " + code + " = ? " + tripCurrency + ".");
        }
        return new CostAmount(estimate, actual, code, exchangeRate);
    }

    public boolean isBooked() {
        return actual != null;
    }

    /** Der Betrag, der zählt: Ist, sobald gebucht, sonst Soll. */
    public BigDecimal effective() {
        return actual != null ? actual : estimate;
    }

    /** Rechnet einen Betrag in dieser Währung mit dem erfassten Kurs in die Reiserwährung (centgenau, kaufmännisch). */
    public BigDecimal toTripCurrency(BigDecimal value) {
        BigDecimal rate = exchangeRate == null ? BigDecimal.ONE : exchangeRate;
        return value.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal effectiveInTripCurrency() {
        return toTripCurrency(effective());
    }

    public BigDecimal estimateInTripCurrency() {
        return estimate == null ? null : toTripCurrency(estimate);
    }

    public BigDecimal actualInTripCurrency() {
        return actual == null ? null : toTripCurrency(actual);
    }
}
