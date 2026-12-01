package com.dmnkels.vacationplanner.common.domain;

/** Wie eine Kostenposition auf die Teilnehmer verteilt wird (#27): gleichmäßig auf alle oder nach Anteilen. */
public enum SplitMode {
    /** Jeder Teilnehmer der Reise trägt dasselbe – auch wer später dazu kommt. */
    EQUAL,
    /** Anteile je Teilnehmer (z. B. 2 : 1 : 1 für ein Doppelzimmer); die Anteile stehen in {@link CostDistribution}. */
    SHARES
}
