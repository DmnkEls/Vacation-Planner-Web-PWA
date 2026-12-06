package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/**
 * Nimmt {@code BookingImportFinished} (#114) entgegen und schickt die Push-Nachricht an den Nutzer, der die Buchung
 * geteilt hat. Das Modul {@code integrations} ist hier nicht bekannt; gelesen wird der JSON-Payload.
 */
@Component
public class BookingImportHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(BookingImportHandler.class);

    record Payload(UUID importId, UUID userId, UUID tripId, String status, String title, String body, String url) {
    }

    private final PushService push;
    private final JsonMapper json = JsonMapper.builder().findAndAddModules().build();

    public BookingImportHandler(PushService push) {
        this.push = push;
    }

    @Override
    public String consumerName() {
        return "notifications.booking-imports";
    }

    @Override
    public String eventType() {
        return "BookingImportFinished";
    }

    @Override
    public void handle(EventEnvelope event) {
        Payload p;
        try {
            p = json.readValue(event.payload(), Payload.class);
        } catch (Exception e) {
            log.warn("[NOTIFY] BookingImportFinished nicht lesbar (eventId={}): {}", event.eventId(), e.toString());
            return;
        }
        if (p.userId() == null) {
            return;
        }
        push.sendToUser(p.userId(), p.title(), p.body(), p.url(), "import-" + p.importId());
    }
}
