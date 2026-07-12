package com.dmnkels.vacationplanner.trips.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Wertobjekt für die Zahlungsbedingungen eines Trips (Anzahlung + Restzahlung).
 * Initial optional; wird vom Sparplan-Modul (M4) ausgewertet.
 *
 * @param depositAmount   Betrag der Anzahlung (optional, falls percent gesetzt)
 * @param depositPercent  Anzahlung in Prozent der Gesamtsumme (optional)
 * @param depositDueDate  Fälligkeit der Anzahlung
 * @param balanceAmount   Restbetrag
 * @param balanceDueDate  Fälligkeit der Restzahlung
 */
public record PaymentTerms(
        BigDecimal depositAmount,
        BigDecimal depositPercent,
        LocalDate depositDueDate,
        BigDecimal balanceAmount,
        LocalDate balanceDueDate) {

    public static PaymentTerms empty() {
        return new PaymentTerms(null, null, null, null, null);
    }
}
