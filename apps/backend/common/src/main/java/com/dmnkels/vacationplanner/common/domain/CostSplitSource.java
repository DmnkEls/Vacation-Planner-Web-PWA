package com.dmnkels.vacationplanner.common.domain;

import java.util.List;
import java.util.UUID;

/**
 * Port: eine Quelle von Kostenbeiträgen für die Kostenverteilung einer Reise (#27) – „wer trägt was, wer hat schon
 * gezahlt, was bleibt offen“. Implementiert von {@code budget} (Kostenpositionen mit ihren Anteilen) und
 * {@code expenses} (gemeinsame Ausgaben). Ausgewertet wird immer neu, damit eine Änderung an der Quelle sofort
 * in allen Summen steht (ADR-0020).
 */
public interface CostSplitSource {
    /** Alle Kostenbeiträge der Reise; leer, wenn die Quelle nichts beiträgt. */
    List<SplitCost> costsOf(UUID tripId);
}
