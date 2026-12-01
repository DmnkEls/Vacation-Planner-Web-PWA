package com.dmnkels.vacationplanner.budget.domain;

import com.dmnkels.vacationplanner.common.domain.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Summen einer Reise in Reiserwährung: gesamt und je Kategorie. „Bezahlt“ zählt alle geleisteten Zahlungen,
 * „offen“ nur, was noch zu zahlen ist (nie negativ, siehe {@link CostItem#openInTripCurrency()}).
 */
public record BudgetSummary(Totals total, List<CategoryTotals> categories) {

    /** estimated = Summe der Soll-Beträge, booked = Summe der Ist-Beträge, total = was zählt (Ist vor Soll). */
    public record Totals(Money estimated, Money booked, Money total, Money paid, Money open) {

        public static final Totals EMPTY = new Totals(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);

        Totals plus(Totals other) {
            return new Totals(estimated.plus(other.estimated), booked.plus(other.booked), total.plus(other.total),
                    paid.plus(other.paid), open.plus(other.open));
        }

        static Totals of(CostItem item) {
            return new Totals(
                    item.amount().estimate() == null ? Money.ZERO : Money.of(item.amount().estimateInTripCurrency()),
                    item.amount().actual() == null ? Money.ZERO : Money.of(item.amount().actualInTripCurrency()),
                    item.effectiveInTripCurrency(), item.paidInTripCurrency(), item.openInTripCurrency());
        }

        public BigDecimal estimatedAsDecimal() {
            return estimated.toBigDecimal();
        }

        public BigDecimal bookedAsDecimal() {
            return booked.toBigDecimal();
        }

        public BigDecimal totalAsDecimal() {
            return total.toBigDecimal();
        }

        public BigDecimal paidAsDecimal() {
            return paid.toBigDecimal();
        }

        public BigDecimal openAsDecimal() {
            return open.toBigDecimal();
        }
    }

    public record CategoryTotals(CostCategory category, Totals totals) {
    }

    public static BudgetSummary of(List<CostItem> items) {
        Map<CostCategory, Totals> byCategory = new EnumMap<>(CostCategory.class);
        Totals total = Totals.EMPTY;
        for (CostItem item : items) {
            Totals contribution = Totals.of(item);
            byCategory.merge(item.category(), contribution, Totals::plus);
            total = total.plus(contribution);
        }
        List<CategoryTotals> categories = new ArrayList<>();
        for (CostCategory category : CostCategory.values()) {
            Totals totals = byCategory.get(category);
            if (totals != null) {
                categories.add(new CategoryTotals(category, totals));
            }
        }
        return new BudgetSummary(total, List.copyOf(categories));
    }
}
