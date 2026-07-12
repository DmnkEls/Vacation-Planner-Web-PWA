package com.dmnkels.vacationplanner.common.outbox;

import java.time.Instant;

/**
 * Ein Outbox-Eintrag: serialisiertes Domain-Event, transaktional mit dem
 * Geschäfts-Schreibzugriff gespeichert. Ein Hintergrund-Worker (OutboxRelay)
 * liefert ihn zuverlässig an NATS aus (ADR-0003).
 *
 * @param type       Event-Typ, z.B. "TripCreated"
 * @param payload    serialisiertes Event (JSON-String)
 * @param occurredAt Zeitpunkt des Ereignisses
 */
public record OutboxEntry(String type, String payload, Instant occurredAt) {
}
