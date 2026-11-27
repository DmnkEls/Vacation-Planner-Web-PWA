package com.dmnkels.vacationplanner.trips.domain;

import java.util.EnumSet;

/**
 * Lebenszyklus einer Reise (#15): Idee → reserviert → festgelegt → gebucht → archiviert.
 *
 * <p>Wechsel sind nur entlang dieser Kette erlaubt; ein Schritt zurück ist jederzeit möglich,
 * damit sich nichts in einer Sackgasse verfährt. Welche Voraussetzungen ein Wechsel braucht,
 * prüft das Aggregat ({@link Trip#moveTo}).
 */
public enum TripStatus {
    /** Idee mit optionalem Ziel und Zeitraum – noch nichts ist fix. */
    IDEA,
    /** Ein Zeitraum ist reserviert und gilt bei allen Beteiligten als belegt. */
    RESERVED,
    /** Festgelegt: der Zeitraum steht, die Reise wird geplant und gebucht. */
    PLANNED,
    /** Gebucht: mindestens eine Unterkunft oder Strecke ist fix. */
    BOOKED,
    /** Abgeschlossen und archiviert; wird erst durch Reaktivieren wieder bearbeitbar. */
    ARCHIVED;

    /** Status, in die von hier aus gewechselt werden darf. */
    public EnumSet<TripStatus> next() {
        return switch (this) {
            case IDEA -> EnumSet.of(RESERVED);
            case RESERVED -> EnumSet.of(IDEA, PLANNED);
            case PLANNED -> EnumSet.of(RESERVED, BOOKED);
            case BOOKED -> EnumSet.of(PLANNED, ARCHIVED);
            case ARCHIVED -> EnumSet.of(PLANNED);
        };
    }

    public boolean canMoveTo(TripStatus target) {
        return target != null && next().contains(target);
    }

    /** Stammdaten lassen sich ändern; archivierte Reisen sind erst nach Reaktivieren offen. */
    public boolean isEditable() {
        return this != ARCHIVED;
    }

    /** Ab hier braucht die Reise zwingend einen Zeitraum von Start bis Ende. */
    public boolean needsPeriod() {
        return this == RESERVED || this == PLANNED || this == BOOKED;
    }
}
