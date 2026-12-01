package com.dmnkels.vacationplanner.common.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Geldbetrag in ganzen Cent (Währung: immer EUR, siehe ADR-0012). Rechnet ausschließlich mit
 * {@code long}-Cent, damit weder Rundungsfehler noch verlorene Cent entstehen.
 *
 * <p>Unveränderlich; {@link #allocate(int)} verteilt einen Betrag cent-genau auf n Teile.
 */
public record Money(long cents) implements Comparable<Money> {

    public static final Money ZERO = new Money(0);

    /** Aus einem Dezimalbetrag; mehr als zwei Nachkommastellen werden kaufmännisch gerundet. */
    public static Money of(BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("Betrag fehlt.");
        }
        return new Money(amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact());
    }

    public static Money ofCents(long cents) {
        return new Money(cents);
    }

    public Money plus(Money other) {
        return new Money(Math.addExact(cents, other.cents));
    }

    public Money minus(Money other) {
        return new Money(Math.subtractExact(cents, other.cents));
    }

    public Money negate() {
        return new Money(-cents);
    }

    public boolean isPositive() {
        return cents > 0;
    }

    public boolean isNegative() {
        return cents < 0;
    }

    /** Dezimaldarstellung mit genau zwei Nachkommastellen. */
    public BigDecimal toBigDecimal() {
        return BigDecimal.valueOf(cents, 2);
    }

    /**
     * Teilt den Betrag auf {@code parts} Teile, ohne einen Cent zu verlieren: Die Summe der Teile
     * ist immer exakt dieser Betrag; ein nicht glatt teilbarer Rest verteilt sich als je ein Cent
     * auf die ersten Teile (bei negativen Beträgen entsprechend als −1 Cent).
     */
    public List<Money> allocate(int parts) {
        if (parts <= 0) {
            throw new IllegalArgumentException("Anzahl der Teile muss größer als 0 sein.");
        }
        long base = cents / parts;
        long remainder = Math.abs(cents % parts);
        long step = cents < 0 ? -1 : 1;
        List<Money> result = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            result.add(new Money(base + (i < remainder ? step : 0)));
        }
        return result;
    }

    /**
     * Teilt den Betrag nach Gewichten auf (z. B. 2 : 1 : 1 für die Kostenverteilung, #27), ohne einen Cent zu
     * verlieren: Jeder Teil ist {@code cents * Gewicht / Summe der Gewichte} abgerundet; die Rest-Cents gehen der
     * Reihe nach je einer an die ersten Teile mit Gewicht – wie bei {@link #allocate(int)}. Ein Gewicht von 0 ergibt 0.
     */
    public List<Money> allocate(List<Integer> weights) {
        if (weights == null || weights.isEmpty()) {
            throw new IllegalArgumentException("Die Verteilung braucht mindestens ein Gewicht.");
        }
        long sum = 0;
        for (int w : weights) {
            if (w < 0) {
                throw new IllegalArgumentException("Gewichte dürfen nicht negativ sein.");
            }
            sum += w;
        }
        if (sum <= 0) {
            throw new IllegalArgumentException("Die Summe der Gewichte muss größer als 0 sein.");
        }
        long[] parts = new long[weights.size()];
        long distributed = 0;
        for (int i = 0; i < weights.size(); i++) {
            parts[i] = Math.floorDiv(cents * weights.get(i), sum);
            distributed += parts[i];
        }
        // Der Rest (Vorzeichen egal: bei negativen Cents rundet floor weg von null) geht je einem auf die ersten Teile mit Gewicht.
        long step = Long.signum(cents - distributed);
        long remainder = Math.abs(cents - distributed);
        for (int i = 0; i < weights.size() && remainder > 0; i++) {
            if (weights.get(i) > 0) {
                parts[i] += step;
                remainder--;
            }
        }
        List<Money> result = new ArrayList<>(weights.size());
        for (long part : parts) {
            result.add(new Money(part));
        }
        return result;
    }

    @Override
    public int compareTo(Money other) {
        return Long.compare(cents, other.cents);
    }

    @Override
    public String toString() {
        return toBigDecimal().toPlainString();
    }
}
