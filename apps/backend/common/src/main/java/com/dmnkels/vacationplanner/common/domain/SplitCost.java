package com.dmnkels.vacationplanner.common.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ein Kostenbeitrag, den ein Fachmodul an die Kostenverteilung meldet (#27): der Betrag, der auf die Teilnehmer
 * verteilt wird, was davon schon bezahlt ist und von wem – alles in Reiserwährung.
 *
 * @param source          Herkunft, z. B. {@code BUDGET} (Kostenposition) oder {@code EXPENSE} (Ausgabe)
 * @param totalInTripCurrency Betrag, der zu tragen ist (bei Positionen: Ist, sobald gebucht, sonst Soll)
 * @param paidBy          je Zahler der bereits geleistete Betrag in Reiserwährung; die Summe ist {@code paidInTripCurrency}
 */
public record SplitCost(UUID id, String source, String title, BigDecimal totalInTripCurrency,
                        BigDecimal paidInTripCurrency, Map<UUID, BigDecimal> paidBy, CostDistribution distribution) {
    public SplitCost {
        totalInTripCurrency = totalInTripCurrency == null ? BigDecimal.ZERO : totalInTripCurrency;
        paidInTripCurrency = paidInTripCurrency == null ? BigDecimal.ZERO : paidInTripCurrency;
        paidBy = paidBy == null ? Map.of() : Map.copyOf(paidBy);
        distribution = distribution == null ? CostDistribution.EQUAL : distribution;
    }
}
