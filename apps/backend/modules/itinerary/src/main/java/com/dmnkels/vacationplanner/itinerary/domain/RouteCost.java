package com.dmnkels.vacationplanner.itinerary.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Kosten einer Strecke (#21) in der erfassten Währung – Ticket, Miete, Sprit oder Fähre.
 *
 * @param amount       Betrag in {@code currency}; leer, wenn nichts erfasst ist
 * @param currency     ISO-4217-Code der erfassten Währung (nach {@link #inTripCurrency} nie leer)
 * @param exchangeRate wie viele Einheiten der Reiserwährung eine Einheit von {@code currency} kostet;
 *                    1 bei Kosten in Reiserwährung
 */
public record RouteCost(BigDecimal amount, String currency, BigDecimal exchangeRate) {

    private static final BigDecimal ONE = BigDecimal.ONE;

    /** Prüft die Eingaben und rundet auf Cent. Ohne Betrag gibt es keine Kosten. */
    public static RouteCost of(BigDecimal amount, String currency, BigDecimal exchangeRate) {
        if (amount == null) {
            return null;
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Die Kosten müssen größer als 0 sein.");
        }
        if (exchangeRate != null && exchangeRate.signum() <= 0) {
            throw new IllegalArgumentException("Der Kurs muss größer als 0 sein.");
        }
        return new RouteCost(amount.setScale(2, RoundingMode.HALF_UP), currency, exchangeRate);
    }

    /**
     * Bindet die Kosten an die Reiserwährung: fehlt die Währung, gilt die Reiserwährung; Kosten in
     * Reiserwährung haben Kurs 1; eine Fremdwährung braucht einen erfassten Kurs (ADR-0015).
     */
    public RouteCost inTripCurrency(String tripCurrency) {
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
        return new RouteCost(amount, c, rate);
    }

    /** Kosten in der Reiserwährung, kaufmännisch auf Cent gerundet. */
    public BigDecimal amountInTripCurrency() {
        if (amount == null || exchangeRate == null || exchangeRate.compareTo(ONE) == 0) {
            return amount;
        }
        return amount.multiply(exchangeRate).setScale(2, RoundingMode.HALF_UP);
    }
}
