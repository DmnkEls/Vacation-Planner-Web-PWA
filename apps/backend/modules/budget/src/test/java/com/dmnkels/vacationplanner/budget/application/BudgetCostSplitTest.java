package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.budget.domain.CostAmount;
import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.Payment;
import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.SplitCost;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Was das Budget der Kostenverteilung meldet (#27): Betrag, der zählt, und wer in Reiserwährung gezahlt hat. */
class BudgetCostSplitTest {
    private final UUID trip = UUID.randomUUID();
    private final UUID anna = UUID.randomUUID();
    private final UUID ben = UUID.randomUUID();

    @Test
    void meldetJedePositionMitZaehlendemBetragUndZahlernInReisewaehrung() {
        CostItem hotel = CostItem.create(null, trip, CostCategory.ACCOMMODATION, "Hotel", null, null,
                new CostAmount(new BigDecimal("1500"), new BigDecimal("1450"), null, null).inTripCurrency("EUR"), null,
                List.of(new Payment(null, null, LocalDate.of(2027, 2, 1), new BigDecimal("300"), LocalDate.of(2027, 1, 28), anna),
                        new Payment(null, null, LocalDate.of(2027, 4, 1), new BigDecimal("1150"), null, null)), 0);
        // 250 USD zu 0,92: 100 bezahlt (92,00 in Reiserwährung), 150 offen – verteilt 2 : 1
        CostItem surfkurs = CostItem.create(null, trip, CostCategory.ACTIVITY, "Surfkurs", null, null,
                new CostAmount(new BigDecimal("250"), null, "USD", new BigDecimal("0.92")).inTripCurrency("EUR"), null,
                List.of(new Payment(null, null, LocalDate.of(2027, 3, 1), new BigDecimal("100"), LocalDate.of(2027, 2, 20), ben)),
                1, CostDistribution.shares(Map.of(anna, 2, ben, 1)));
        BudgetService budget = mock(BudgetService.class);
        when(budget.list(trip)).thenReturn(List.of(hotel, surfkurs));

        List<SplitCost> costs = new BudgetCostSplit(budget).costsOf(trip);

        assertThat(costs).hasSize(2);
        assertThat(costs.get(0).source()).isEqualTo(BudgetCostSplit.SOURCE);
        assertThat(costs.get(0).title()).isEqualTo("Hotel");
        // gebucht zählt der Ist-Preis statt der Schätzung
        assertThat(costs.get(0).totalInTripCurrency()).isEqualByComparingTo("1450.00");
        assertThat(costs.get(0).paidInTripCurrency()).isEqualByComparingTo("300.00");
        assertThat(costs.get(0).paidBy()).containsOnlyKeys(anna);
        assertThat(costs.get(0).paidBy().get(anna)).isEqualByComparingTo("300.00");
        assertThat(costs.get(0).distribution()).isEqualTo(CostDistribution.EQUAL);

        assertThat(costs.get(1).totalInTripCurrency()).isEqualByComparingTo("230.00");
        assertThat(costs.get(1).paidInTripCurrency()).isEqualByComparingTo("92.00");
        assertThat(costs.get(1).paidBy()).containsOnlyKeys(ben);
        assertThat(costs.get(1).paidBy().get(ben)).isEqualByComparingTo("92.00");
        assertThat(costs.get(1).distribution().weightsFor(List.of(anna, ben)).values()).containsExactly(2, 1);
    }

    @Test
    void ohneZahlungHatNiemandGezahlt() {
        CostItem position = CostItem.create(null, trip, CostCategory.OTHER, "Mietwagen", null, null,
                new CostAmount(new BigDecimal("600"), null, null, null).inTripCurrency("EUR"), null, List.of(), 0);
        BudgetService budget = mock(BudgetService.class);
        when(budget.list(trip)).thenReturn(List.of(position));

        SplitCost cost = new BudgetCostSplit(budget).costsOf(trip).get(0);

        assertThat(cost.paidInTripCurrency()).isEqualByComparingTo("0");
        assertThat(cost.paidBy()).isEmpty();
        assertThat(cost.totalInTripCurrency()).isEqualByComparingTo("600.00");
    }
}
