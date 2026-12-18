package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import tools.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Nimmt {@code ActivityReminderDue} entgegen und legt die Erinnerung an den Ausflug von morgen an. Die Zustellung per
 * Web Push übernimmt der {@link PushDispatcher}, wie bei den Fristen.
 */
@Component("notificationsActivityReminderHandler")
public class ActivityReminderHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(ActivityReminderHandler.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** Was {@code ActivityReminderDue} als JSON mitbringt; unbekannte Felder werden ignoriert. */
    record Payload(UUID eventId, UUID tripId, UUID activityId, String title, LocalDate date, LocalTime startTime,
                   String placeName, Instant occurredAt) {
    }

    private final NotificationService notifications;
    private final PushDispatcher push;
    private final JsonMapper json = JsonMapper.builder().findAndAddModules().build();

    public ActivityReminderHandler(NotificationService notifications, PushDispatcher push) {
        this.notifications = notifications;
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
        String title = "Morgen: " + payload.title();
        StringBuilder body = new StringBuilder();
        if (payload.startTime() != null) {
            body.append("Um ").append(payload.startTime().format(TIME)).append(" Uhr");
        }
        if (payload.placeName() != null && !payload.placeName().isBlank()) {
            body.append(body.isEmpty() ? "" : " · ").append(payload.placeName());
        }
        Instant at = payload.occurredAt() != null ? payload.occurredAt() : event.occurredAt();
        Notification stored = notifications.store(new Notification(UUID.randomUUID(), event.eventId(), payload.tripId(),
                "ACTIVITY_REMINDER", title, body.toString(), payload.date(), null, null, at));
        push.deliver(stored);
    }
}
