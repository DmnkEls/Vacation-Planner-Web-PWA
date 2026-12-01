package com.dmnkels.vacationplanner.leave.domain;

/** Art eines selbst eingetragenen Tages (#33). */
public enum LeaveKind {
    /** Ein Urlaubstag ohne Reise – zählt gegen das Kontingent. */
    LEAVE,
    /** Ein Tag, an dem kein Urlaub genommen werden soll (Betriebsschluss, Hochzeit, Dienstreise) – die Empfehlung lässt ihn außen vor. */
    BLOCKED
}
