package com.dmnkels.vacationplanner.common.outbox;

/**
 * Port für die Outbox. Applikationscode schreibt OutboxEntries
 * transaktional mit; ein Hintergrund-Worker liest und stellt sie zu.
 */
public interface OutboxRepository {

    void append(OutboxEntry entry);
}
