package com.dmnkels.vacationplanner.common.outbox;

/**
 * Ein Outbox-Eintrag (Skeleton für M3: transaktionales Speichern von Events,
 * asynchroner Worker published sie an NATS). Wird in M1 noch nicht aktiv genutzt.
 *
 * @param aggregateType z.B. "Trip"
 * @param aggregateId   ID des Aggregats als String
 * @param type          Event-Typ, z.B. "TripCreated"
 * @param payload       Serialisiertes Event (später JSON)
 */
public record OutboxEntry(String aggregateType, String aggregateId, String type, String payload) {
}
