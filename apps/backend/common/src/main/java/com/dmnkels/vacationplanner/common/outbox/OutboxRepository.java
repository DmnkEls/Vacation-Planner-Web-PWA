package com.dmnkels.vacationplanner.common.outbox;

/**
 * Port für die Outbox (Skeleton, M3). Applikationscode schreibt OutboxEntries
 * transaktional mit; ein Hintergrund-Worker liest und published sie.
 */
public interface OutboxRepository {

    void append(OutboxEntry entry);
}
