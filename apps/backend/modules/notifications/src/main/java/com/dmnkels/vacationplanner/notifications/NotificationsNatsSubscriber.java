package com.dmnkels.vacationplanner.notifications;

import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Erster NATS-Consumer: abonniert den gesamten Domänen-Subject-Baum vacation.>
 * und protokolliert jedes Event (M3). Später (M4+) erzeugt er daraus echte
 * In-App-/Mail-/Web-Push-Notifications.
 *
 * <p>Nutzt einen Core-Dispatcher (Live-Support); die persistente Speicherung
 * übernimmt parallel der JetStream VACATION.
 */
@Component
public class NotificationsNatsSubscriber {

    private static final Logger log = LoggerFactory.getLogger(NotificationsNatsSubscriber.class);

    private final Connection connection;

    public NotificationsNatsSubscriber(Connection connection) {
        this.connection = connection;
    }

    @PostConstruct
    void subscribe() {
        Dispatcher dispatcher = connection.createDispatcher((msg) -> {
            String subject = msg.getSubject();
            String payload = new String(msg.getData(), StandardCharsets.UTF_8);
            log.info("[NOTIFY] Event empfangen subject={} payload={}", subject, payload);
        });
        dispatcher.subscribe("vacation.>");
        log.info("[NOTIFY] Subscriber aktiv für 'vacation.>'");
    }
}
