package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.domain.BudgetSummary;

import java.math.BigDecimal;

/**
 * Summen in Reiserwährung.
 *
 * @param estimated Summe der Soll-Beträge
 * @param booked    Summe der Ist-Beträge
 * @param total     was zählt: Ist, sobald gebucht, sonst Soll
 * @param paid      bereits geleistete Zahlungen
 * @param open      noch zu zahlen; je Position nie negativ
 */
public record TotalsResponse(BigDecimal estimated, BigDecimal booked, BigDecimal total, BigDecimal paid, BigDecimal open) {

    public static TotalsResponse from(BudgetSummary.Totals totals) {
        return new TotalsResponse(totals.estimatedAsDecimal(), totals.bookedAsDecimal(), totals.totalAsDecimal(),
                totals.paidAsDecimal(), totals.openAsDecimal());
    }
}
