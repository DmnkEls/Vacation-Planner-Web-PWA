package com.dmnkels.vacationplanner.notifications.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Ein Eintrag im Benachrichtigungskanal einer Reise (#22, #28). Text und Daten stehen fertig drin; die Zustellung
 * per Web Push (mit #28) baut darauf auf.
 *
 * @param type    Art der Meldung, z. B. {@code DEADLINE_REMINDER}
 * @param dueOn   Fälligkeit bei Fristen-Erinnerungen; leer bei anderen Meldungen
 * @param amount  Betrag in {@code currency}, wenn die Meldung von Geld handelt; sonst leer
 */
public record Notification(UUID id, UUID eventId, UUID tripId, String type, String title, String body,
                           LocalDate dueOn, BigDecimal amount, String currency, Instant createdAt) {
}
