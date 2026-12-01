package com.dmnkels.vacationplanner.budget.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BudgetSummaryTest {

    final UUID trip = UUID.randomUUID();
    final UUID user = UUID.randomUUID();

    CostItem item(CostCategory category, String estimate, String actual, String bezahlt) {
        CostAmount amount = new CostAmount(estimate == null ? null : new BigDecimal(estimate),
                actual == null ? null : new BigDecimal(actual), null, null).inTripCurrency("EUR");
        List<Payment> payments = bezahlt == null ? List.of()
                : List.of(new Payment(UUID.randomUUID(), null, LocalDate.of(2027, 2, 1), new BigDecimal(bezahlt),
                        LocalDate.of(2027, 2, 1), user));
        return CostItem.create(null, trip, category, "Position", null, null, amount, null, payments, 0);
    }

    @Test
    void summenJeKategorieUndGesamt() {
        BudgetSummary summary = BudgetSummary.of(List.of(
                item(CostCategory.TRANSPORT, "900", "820", "820"),
                item(CostCategory.ACCOMMODATION, "1500", null, "300"),
                item(CostCategory.ACCOMMODATION, "200", "180", null)));

        assertThat(summary.total().estimatedAsDecimal()).isEqualByComparingTo("2600.00");
        assertThat(summary.total().bookedAsDecimal()).isEqualByComparingTo("1000.00");
        assertThat(summary.total().totalAsDecimal()).isEqualByComparingTo("2500.00");
        assertThat(summary.total().paidAsDecimal()).isEqualByComparingTo("1120.00");
        assertThat(summary.total().openAsDecimal()).isEqualByComparingTo("1380.00");

        assertThat(summary.categories()).hasSize(2);
        assertThat(summary.categories().get(0).category()).isEqualTo(CostCategory.ACCOMMODATION);
        assertThat(summary.categories().get(0).totals().totalAsDecimal()).isEqualByComparingTo("1680.00");
        assertThat(summary.categories().get(0).totals().openAsDecimal()).isEqualByComparingTo("1380.00");
        assertThat(summary.categories().get(1).category()).isEqualTo(CostCategory.TRANSPORT);
        assertThat(summary.categories().get(1).totals().openAsDecimal()).isEqualByComparingTo("0.00");
    }

    @Test
    void ohnePositionenIstAllesNull() {
        BudgetSummary summary = BudgetSummary.of(List.of());

        assertThat(summary.total().totalAsDecimal()).isEqualByComparingTo("0.00");
        assertThat(summary.total().openAsDecimal()).isEqualByComparingTo("0.00");
        assertThat(summary.categories()).isEmpty();
    }
}
