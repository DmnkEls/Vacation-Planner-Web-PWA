package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.notifications.domain.Notification;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stellt Push außerhalb des Event-Relays zu: Der Relay liefert Events nacheinander, und ein Push-Dienst, der nicht
 * antwortet, darf keine anderen Events aufhalten. Ein Fehler beim Senden wird geloggt, nicht geworfen – das Event
 * gilt als verarbeitet, der Eintrag steht im Kanal der Reise.
 */
@Component
public class PushDispatcher {

    private static final Logger log = LoggerFactory.getLogger(PushDispatcher.class);

    private final PushService push;
    private final ExecutorService executor;

    public PushDispatcher(PushService push) {
        this.push = push;
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public void deliver(Notification notification) {
        executor.submit(() -> {
            try {
                push.deliver(notification);
            } catch (Exception e) {
                log.warn("[PUSH] Zustellung des Eintrags {} fehlgeschlagen: {}", notification.id(), e.toString());
            }
        });
    }

    /** Nachricht an alle Geräte einer Person, asynchron wie {@link #deliver}. */
    public void sendToUser(UUID userId, String title, String body, String url, String tag) {
        executor.submit(() -> {
            try {
                push.sendToUser(userId, title, body, url, tag);
            } catch (Exception e) {
                log.warn("[PUSH] Nachricht an Nutzer {} fehlgeschlagen: {}", userId, e.toString());
            }
        });
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
