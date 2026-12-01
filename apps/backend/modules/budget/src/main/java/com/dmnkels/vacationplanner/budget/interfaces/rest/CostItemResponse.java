package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Kostenposition mit allen Summen in Reiserwährung: bezahlt und offen ergeben sich aus den Zahlungen, die nächste
 * Fälligkeit ist der früheste noch offene Zahltag.
 *
 * @param totalInTripCurrency          Betrag, der zählt: Ist, sobald gebucht, sonst Soll
 * @param nextDueAmountInTripCurrency   Summe der offenen Zahlungen am Tag der nächsten Fälligkeit; leer ohne Fälligkeit
 */
public record CostItemResponse(
        UUID id,
        UUID tripId,
        CostCategory category,
        String title,
        ReferenceType referenceType,
        UUID referenceId,
        BigDecimal estimate,
        BigDecimal actual,
        String currency,
        BigDecimal exchangeRate,
        UUID bookedBy,
        BigDecimal estimateInTripCurrency,
        BigDecimal actualInTripCurrency,
        BigDecimal totalInTripCurrency,
        BigDecimal paidInTripCurrency,
        BigDecimal openInTripCurrency,
        LocalDate nextDueDate,
        BigDecimal nextDueAmountInTripCurrency,
        List<PaymentResponse> payments,
        int position) {

    public static CostItemResponse from(CostItem item) {
        List<PaymentResponse> payments = item.payments().stream()
                .map(p -> new PaymentResponse(p.id(), p.date(), p.amount(), p.paidOn(), p.paidBy())).toList();
        return new CostItemResponse(item.id(), item.tripId(), item.category(), item.title(), item.referenceType(),
                item.referenceId(), item.amount().estimate(), item.amount().actual(), item.amount().currency(),
                item.amount().exchangeRate(), item.bookedBy(), item.amount().estimateInTripCurrency(),
                item.amount().actualInTripCurrency(), item.effectiveInTripCurrency().toBigDecimal(),
                item.paidInTripCurrency().toBigDecimal(), item.openInTripCurrency().toBigDecimal(), item.nextDueDate(),
                item.nextDueAmountInTripCurrency(), payments, item.position());
    }
}
