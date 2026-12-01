package com.dmnkels.vacationplanner.common.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * Port: die Feiertage eines Zeitraums (ADR-0015: Feiertage kommen aus einer Bibliothek, nicht aus einem Dienst).
 * Implementiert vom Modul {@code integrations} (#17); abhängig ist z. B. {@code leave} (#33).
 *
 * <p>Die Region ist das Kürzel eines Bundeslands (klein, z. B. {@code nw}); null oder leer bedeutet bundesweit.
 * Eine unbekannte Region wird mit {@link IllegalArgumentException} abgelehnt.
 */
public interface Holidays {

    /** Feiertage von {@code from} bis {@code to} (einschließlich), aufsteigend nach Datum. */
    List<Holiday> holidays(LocalDate from, LocalDate to, String subdivision);
}
