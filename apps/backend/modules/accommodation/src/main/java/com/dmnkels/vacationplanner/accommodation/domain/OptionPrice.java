package com.dmnkels.vacationplanner.accommodation.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Preis einer Unterkunfts-Option: Betrag in der erfassten Währung, je Nacht oder für den ganzen
 * Aufenthalt. Alle abgeleiteten Beträge sind kaufmännisch auf Cent gerundet (HALF_UP).
 *
 * @param amount       Betrag in {@code currency}; leer ohne Preis
 * @param unit         {@code TOTAL} oder {@code PER_NIGHT} (Vorgabe TOTAL)
 * @param nights       Nächte des Aufenthalts; leer, wenn noch offen
 * @param currency     ISO-4217-Code der erfassten Währung (nach {@link #inTripCurrency} nie leer)
 * @param exchangeRate wie viele Einheiten der Reiserwährung eine Einheit von {@code currency} kostet;
 *                    1 bei einem Preis in Reiserwährung
 */
public record OptionPrice(BigDecimal amount, PriceUnit unit, Integer nights, String currency, BigDecimal exchangeRate) {

    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final int MAX_NIGHTS = 365;

    /** Prüft die Eingaben und rundet den Betrag auf Cent. Ohne Betrag bleibt der Preis leer. */
    public static OptionPrice of(BigDecimal amount, PriceUnit unit, Integer nights, String currency,
                                 BigDecimal exchangeRate) {
        if (amount != null) {
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException("Der Preis muss größer als 0 sein.");
            }
            amount = amount.setScale(2, RoundingMode.HALF_UP);
        }
        if (nights != null && (nights < 1 || nights > MAX_NIGHTS)) {
            throw new IllegalArgumentException("Die Anzahl der Nächte muss zwischen 1 und " + MAX_NIGHTS + " liegen.");
        }
        if (exchangeRate != null && exchangeRate.signum() <= 0) {
            throw new IllegalArgumentException("Der Kurs muss größer als 0 sein.");
        }
        return new OptionPrice(amount, unit == null ? PriceUnit.TOTAL : unit, nights, currency, exchangeRate);
    }


    /**
     * Ergänzt Währung und Kurs anhand der Reiserwährung: Fehlt die Währung, gilt die Reiserwährung;
     * ein Preis in Reiserwährung hat Kurs 1; eine Fremdwährung braucht einen erfassten Kurs
     * (kein automatischer Kursabruf, ADR-0015).
     */
    public OptionPrice inTripCurrency(String tripCurrency) {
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
                throw new IllegalArgumentException("Ein Preis in Reiserwährung hat den Kurs 1 – ein abweichender Kurs passt nicht dazu.");
            }
            rate = ONE;
        } else if (rate == null) {
            throw new IllegalArgumentException("Für einen Preis in " + c + " fehlt der Kurs: 1 " + c + " = ? " + tripCurrency + ".");
        }
        return new OptionPrice(amount, unit, nights, c, rate);
    }

    /** Gesamtpreis in der erfassten Währung: „je Nacht“ mal Nächte. */
    public BigDecimal total() {
        if (amount == null) {
            return null;
        }
        if (unit != PriceUnit.PER_NIGHT) {
            return amount;
        }
        return nights == null ? null : amount.multiply(BigDecimal.valueOf(nights)).setScale(2, RoundingMode.HALF_UP);
    }

    /** Preis je Nacht in der erfassten Währung: Gesamtpreis durch Nächte. */
    public BigDecimal perNight() {
        if (amount == null) {
            return null;
        }
        if (unit == PriceUnit.PER_NIGHT) {
            return amount;
        }
        return nights == null ? null : amount.divide(BigDecimal.valueOf(nights), 2, RoundingMode.HALF_UP);
    }

    /** Rechnet einen Betrag mit dem erfassten Kurs in die Reiserwährung um. */
    public BigDecimal convert(BigDecimal value) {
        if (value == null || exchangeRate == null || exchangeRate.compareTo(ONE) == 0) {
            return value;
        }
        return value.multiply(exchangeRate).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal totalInTripCurrency() {
        return convert(total());
    }

    public BigDecimal perNightInTripCurrency() {
        return convert(perNight());
    }
}
