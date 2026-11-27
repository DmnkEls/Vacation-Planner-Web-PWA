package com.dmnkels.vacationplanner.common.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Port: die Reiserwährung (ISO-4217) einer Reise. Sie ist die maßgebliche Währung für alle
 * Vergleiche; Implementierung liegt im Modul {@code trips}, abhängig sind z. B.
 * {@code accommodation} (#19) und {@code budget} (#26).
 */
public interface TripCurrencies {

    /** Reiserwährung der Reise; leer, wenn es die Reise nicht gibt. */
    Optional<String> currencyOf(UUID tripId);

    /** Reiserwährung der Reise; „EUR“, falls es die Reise nicht gibt. */
    default String currencyOfOrDefault(UUID tripId) {
        return currencyOf(tripId).orElse("EUR");
    }
}
