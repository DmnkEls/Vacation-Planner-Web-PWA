package com.dmnkels.vacationplanner.common.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Umschlag eines zugestellten Events. Module bekommen Typ, Aggregat-ID und Payload
 * (JSON) – ohne Transport-Typen und ohne Parsing-Pflicht.
 *
 * @param eventId     eindeutige Event-ID (Idempotenz-Schlüssel)
 * @param type        Event-Typ, z. B. "TripDeleted"
 * @param aggregateId ID des betroffenen Aggregats (bei Trip-Events die tripId)
 * @param occurredAt  Zeitpunkt des Ereignisses
 * @param payload     serialisiertes Event (JSON)
 */
public record EventEnvelope(UUID eventId, String type, UUID aggregateId, Instant occurredAt, String payload) {
}
