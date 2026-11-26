package com.dmnkels.vacationplanner.common.events;

/**
 * Konsument-Port: Module registrieren Handler als Spring-Beans, das Messaging
 * (bootstrap) hängt je Handler einen Durable Consumer mit Ack und Inbox-Idempotenz ein.
 *
 * <p>Zustellung ist at-least-once; Idempotenz stellt die Inbox sicher. Der Handler läuft
 * in einer Transaktion – wirft er, wird die Nachricht erneut zugestellt.
 */
public interface EventHandler {

    /** Stabiler, eindeutiger Name des Konsumenten, z. B. {@code collaboration.trip-deleted}. */
    String consumerName();

    /** Event-Typ ({@code TripDeleted}) oder {@code >} für alle Events. */
    String eventType();

    void handle(EventEnvelope event);
}
