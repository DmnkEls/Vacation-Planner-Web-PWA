package com.dmnkels.vacationplanner.common.domain;

import java.util.UUID;

/**
 * Sperrt eine Reise für schreibende Zugriffe über die Modulgrenzen hinweg (ADR-0002): Wer etwas an
 * einer Reise ändert, sperrt ihre Zeile bis zum Ende der laufenden Transaktion. Zwei parallele
 * Anfragen laufen damit nacheinander – Prüfungen wie „Position = max + 1“ oder „keine Überschneidung“
 * sehen dann immer den Stand des Vorgängers, statt beide zugelassen zu werden.
 */
public interface TripWriteLock {

    /**
     * Sperrt die Reise {@code tripId} bis zum Commit der laufenden Transaktion ({@code SELECT … FOR UPDATE});
     * ein zweiter Aufrufer derselben Reise wartet, bis diese Transaktion endet. Ohne laufende Transaktion
     * lehnt JPA die Sperre ab – aufrufende Methoden sind deshalb transaktional.
     */
    void acquire(UUID tripId);
}
