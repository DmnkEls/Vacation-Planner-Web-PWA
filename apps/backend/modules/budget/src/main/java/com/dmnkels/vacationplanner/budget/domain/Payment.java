package com.dmnkels.vacationplanner.budget.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Eine Zahlung an einer Kostenposition: An- oder Restzahlung mit Fälligkeit und Betrag in der Währung der Position.
 * Ist {@code paidOn} gesetzt, wurde sie geleistet – dann gehört auch {@code paidBy} dazu.
 */
public record Payment(UUID id, UUID costItemId, LocalDate date, BigDecimal amount, LocalDate paidOn, UUID paidBy) {

    public Payment {
        if (date == null) {
            throw new IllegalArgumentException("Eine Zahlung braucht ein Datum.");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Der Betrag einer Zahlung muss größer als 0 sein.");
        }
        amount = amount.setScale(2, RoundingMode.HALF_UP);
        if (paidOn != null && paidBy == null) {
            throw new IllegalArgumentException("Wenn eine Zahlung als bezahlt markiert ist, fehlt „bezahlt von“.");
        }
        if (paidOn == null && paidBy != null) {
            throw new IllegalArgumentException("„Bezahlt von“ gehört zu einer Zahlung, die bereits geleistet wurde.");
        }
    }

    public boolean isPaid() {
        return paidOn != null;
    }

    /** Neue, noch nicht geleistete Zahlung mit eigener Id. */
    public static Payment planned(UUID costItemId, LocalDate date, BigDecimal amount) {
        return new Payment(UUID.randomUUID(), costItemId, date, amount, null, null);
    }
}
