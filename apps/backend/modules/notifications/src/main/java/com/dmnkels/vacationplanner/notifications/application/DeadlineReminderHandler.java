package com.dmnkels.vacationplanner.notifications.application;

import tools.jackson.databind.json.JsonMapper;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * Nimmt {@code DeadlineReminderDue} der Fristenliste (#22) entgegen und legt einen Eintrag im
 * Benachrichtigungskanal der Reise an – mit fertigem Text, auf dem die Zustellung per Web Push aufbaut (#28).
 * Das Modul {@code deadlines} ist hier nicht bekannt; gelesen wird der JSON-Payload.
 */
@Component("notificationsDeadlineReminderHandler")
public class DeadlineReminderHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(DeadlineReminderHandler.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    /** Was {@code DeadlineReminderDue} als JSON mitbringt; unbekannte Felder werden ignoriert. */
    record Payload(UUID eventId, UUID tripId, String kind, UUID referenceId, String title, LocalDate dueOn,
                   int daysBefore, BigDecimal amountInTripCurrency, String currency, Instant occurredAt) {
    }

    private final NotificationService notifications;
    private final PushDispatcher push;
    private final JsonMapper json = JsonMapper.builder().findAndAddModules().build();

    public DeadlineReminderHandler(NotificationService notifications, PushDispatcher push) {
        this.notifications = notifications;
        this.push = push;
    }

    @Override
    public String consumerName() {
        return "notifications.deadline-reminders";
    }

    @Override
    public String eventType() {
        return "DeadlineReminderDue";
    }

    @Override
    public void handle(EventEnvelope event) {
        Payload payload;
        try {
            payload = json.readValue(event.payload(), Payload.class);
        } catch (Exception e) {
            log.warn("[NOTIFY] DeadlineReminderDue nicht lesbar (eventId={}): {}", event.eventId(), e.toString());
            return;
        }
        String what = label(payload.kind()) + " „" + payload.title() + "“";
        String title = payload.daysBefore() == 1 ? "Morgen fällig: " + payload.title()
                : "In " + payload.daysBefore() + " Tagen: " + payload.title();
        StringBuilder body = new StringBuilder(what).append(" am ").append(payload.dueOn().format(DATE));
        if (payload.amountInTripCurrency() != null) {
            body.append(" – ").append(String.format(Locale.GERMANY, "%,.2f", payload.amountInTripCurrency()));
            if (payload.currency() != null) {
                body.append(' ').append(payload.currency());
            }
        }
        Instant at = payload.occurredAt() != null ? payload.occurredAt() : event.occurredAt();
        Notification stored = notifications.store(new Notification(UUID.randomUUID(), event.eventId(), payload.tripId(),
                "DEADLINE_REMINDER", title, body.toString(), payload.dueOn(), payload.amountInTripCurrency(),
                payload.currency(), at));
        // Auch bei wiederholtem Event harmlos: der Push-Dienst bekommt jeden Eintrag je Gerät nur einmal.
        push.deliver(stored);
    }

    /** Sprechende Bezeichnung der Fristen-Art; unbekannte Arten bleiben unbenannt. */
    static String label(String kind) {
        if (kind == null) {
            return "Frist";
        }
        return switch (kind) {
            case "BUDGET_PAYMENT" -> "Zahlung";
            case "ACCOMMODATION_CANCELLATION" -> "Kostenlose Stornierung";
            case "ACCOMMODATION_CHECKIN" -> "Check-in";
            case "ROUTE_BOARDING" -> "Boarding";
            default -> "Frist";
        };
    }
}
