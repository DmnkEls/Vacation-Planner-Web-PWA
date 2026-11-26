package com.dmnkels.vacationplanner.notifications;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Notifications-Konsument: bekommt alle Domain-Events (Durable Consumer, at-least-once)
 * und fächert sie später zu Mails/Push auf. Bis dahin wird nur der Eingang geloggt –
 * bewusst ohne Payload, denn der kann personenbezogene Daten enthalten.
 */
@Component
public class NotificationsEventHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(NotificationsEventHandler.class);

    @Override
    public String consumerName() {
        return "notifications.all-events";
    }

    @Override
    public String eventType() {
        return ">";
    }

    @Override
    public void handle(EventEnvelope event) {
        log.info("[NOTIFY] Event {} empfangen: type={} aggregate={}",
                event.eventId(), event.type(), event.aggregateId());
    }
}
