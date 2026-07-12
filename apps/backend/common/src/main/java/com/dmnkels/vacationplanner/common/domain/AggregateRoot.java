package com.dmnkels.vacationplanner.common.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Basisklasse für Aggregate Roots. Sammelt während einer Transaktion registrierte
 * Domain-Events; die Application-Schicht zieht sie nach dem Speichern ab und
 * veröffentlicht sie über den {@code EventBus}.
 */
public abstract class AggregateRoot {

    private final List<DomainEvent> events = new ArrayList<>();

    protected void registerEvent(DomainEvent event) {
        events.add(event);
    }

    /** Liefert die gesammelten Events und leert den Puffer (einmalig). */
    public List<DomainEvent> pullEvents() {
        var snapshot = List.copyOf(events);
        events.clear();
        return snapshot;
    }

    public List<DomainEvent> peekEvents() {
        return Collections.unmodifiableList(events);
    }
}
