package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

/**
 * Nimmt {@code FlightStatusChanged} (#159) entgegen und legt einen Eintrag im Benachrichtigungskanal der Reise an –
 * mit Push an alle Teilnehmer. Das Modul {@code integrations} ist hier nicht bekannt; gelesen wird der JSON-Payload.
 */
@Component
public class FlightStatusHandler implements EventHandler {

    /** Art der Meldung im Kanal der Reise. */
    public static final String TYPE = "FLIGHT_STATUS";

    private static final Logger log = LoggerFactory.getLogger(FlightStatusHandler.class);

    record Payload(UUID tripId, UUID routeId, String title, String body, Instant occurredAt) {
    }

    private final NotificationService notifications;
    private final PushDispatcher push;
    private final JsonMapper json = JsonMapper.builder().findAndAddModules().build();

    public FlightStatusHandler(NotificationService notifications, PushDispatcher push) {
        this.notifications = notifications;
        this.push = push;
    }

    @Override
    public String consumerName() {
        return "notifications.flight-status";
    }

    @Override
    public String eventType() {
        return "FlightStatusChanged";
    }

    @Override
    public void handle(EventEnvelope event) {
        Payload payload;
        try {
            payload = json.readValue(event.payload(), Payload.class);
        } catch (Exception e) {
            log.warn("[NOTIFY] FlightStatusChanged nicht lesbar (eventId={}): {}", event.eventId(), e.toString());
            return;
        }
        if (payload.tripId() == null || payload.title() == null || payload.body() == null) {
            return;
        }
        Instant at = payload.occurredAt() != null ? payload.occurredAt() : event.occurredAt();
        Notification stored = notifications.store(new Notification(UUID.randomUUID(), event.eventId(), payload.tripId(),
                TYPE, shorten(payload.title(), 255), shorten(payload.body(), 1000), null, null, null, at));
        push.deliver(stored);
    }

    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
