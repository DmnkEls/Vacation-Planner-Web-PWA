package com.dmnkels.vacationplanner.common.outbox;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Outbox-Eintrag: serialisiertes Domain-Event, transaktional mit dem
 * Geschäfts-Schreibzugriff gespeichert. Ein Hintergrund-Worker (OutboxRelay)
 * liefert ihn zuverlässig an NATS aus (ADR-0003, ADR-0009).
 *
 * @param id          Event-ID (wird zur Nats-Msg-Id und Inbox-Schlüssel)
 * @param type        Event-Typ, z.B. "TripCreated"
 * @param aggregateId ID des auslösenden Aggregats
 * @param payload     serialisiertes Event (JSON-String)
 * @param occurredAt  Zeitpunkt des Ereignisses
 */
public record OutboxEntry(UUID id, String type, UUID aggregateId, String payload, Instant occurredAt) {
}
