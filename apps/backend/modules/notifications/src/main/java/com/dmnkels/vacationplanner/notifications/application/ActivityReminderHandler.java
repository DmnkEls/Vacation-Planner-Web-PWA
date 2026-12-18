package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import tools.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Nimmt {@code ActivityReminderDue} entgegen und schickt die Erinnerung als Push an genau die Person, deren Einstellung
 * sie ausgelöst hat. Die Erinnerung steht bewusst nicht im Kanal der Reise, damit andere sie nicht zu sehen bekommen.
 */
@Component("notificationsActivityReminderHandler")
public class ActivityReminderHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(ActivityReminderHandler.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** Was {@code ActivityReminderDue} als JSON mitbringt; unbekannte Felder werden ignoriert. */
    record Payload(UUID eventId, UUID tripId, UUID activityId, String title, LocalDate date, LocalTime startTime,
                   String placeName, int daysBefore, UUID recipientId) {
    }

    private final PushDispatcher push;
    private final JsonMapper json = JsonMapper.builder().findAndAddModules().build();

    public ActivityReminderHandler(PushDispatcher push) {
        this.push = push;
    }

    @Override
    public String consumerName() {
        return "notifications.activity-reminders";
    }

    @Override
    public String eventType() {
        return "ActivityReminderDue";
    }

    @Override
    public void handle(EventEnvelope event) {
        Payload payload;
        try {
            payload = json.readValue(event.payload(), Payload.class);
        } catch (Exception e) {
            log.warn("[NOTIFY] ActivityReminderDue nicht lesbar (eventId={}): {}", event.eventId(), e.toString());
            return;
        }
        if (payload.recipientId() == null) {
            log.warn("[NOTIFY] ActivityReminderDue ohne Empfänger (eventId={})", event.eventId());
            return;
        }
        String when = switch (payload.daysBefore()) {
            case 0 -> "Heute: ";
            case 2 -> "Übermorgen: ";
            default -> "Morgen: ";
        };
        StringBuilder body = new StringBuilder();
        if (payload.startTime() != null) {
            body.append("Um ").append(payload.startTime().format(TIME)).append(" Uhr");
        }
        if (payload.placeName() != null && !payload.placeName().isBlank()) {
            body.append(body.isEmpty() ? "" : " · ").append(payload.placeName());
        }
        push.sendToUser(payload.recipientId(), when + payload.title(), body.toString(),
                "/trips/" + payload.tripId(), "activity-reminder-" + payload.activityId() + "-" + payload.date());
    }
}
