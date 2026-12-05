package com.dmnkels.vacationplanner.integrations.exchange;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * Referenzkurse der EZB eines Tages: wie viele Einheiten einer Währung ein Euro kostet ({@code EUR} selbst = 1).
 *
 * @param date  Tag, für den die EZB die Kurse festgestellt hat (an Wochenenden und Feiertagen der letzte Werktag)
 * @param perEur ISO-4217-Code → Einheiten je Euro
 */
public record EcbRates(LocalDate date, Map<String, BigDecimal> perEur) {

    public EcbRates {
        perEur = Map.copyOf(perEur);
    }

    /** Einheiten von {@code currency} je Euro; {@code null}, wenn die EZB die Währung nicht führt. */
    public BigDecimal perEur(String currency) {
        return "EUR".equals(currency) ? BigDecimal.ONE : perEur.get(currency);
    }
}
