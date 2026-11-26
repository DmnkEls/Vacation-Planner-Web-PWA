package com.dmnkels.vacationplanner.messaging;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Stellt Outbox-Einträge prozessintern an die passenden {@link EventHandler} zu (ADR-0014). Das
 * ersetzt den früheren Transport über NATS/JetStream; Outbox und Inbox bleiben und mit ihnen die
 * Zusicherungen aus ADR-0009 und ADR-0010:
 * <ul>
 *   <li>Jeder Handler läuft in einer eigenen Transaktion. Die Inbox sorgt dafür, dass ein Event pro
 *       Konsument höchstens einmal wirkt (at-least-once zugestellt, idempotent verarbeitet).</li>
 *   <li>Wirft ein Handler, gilt der Eintrag als nicht zugestellt: Der Relay nimmt ihn später erneut
 *       (mit Backoff). Die Handler, die schon erfolgreich waren, überspringen ihn dann über die Inbox.</li>
 * </ul>
 */
@Component
public class LocalEventPublisher {

    /** Event-Typ, mit dem ein Handler alle Events abonniert (siehe {@link EventHandler#eventType()}). */
    private static final String ALL_EVENTS = ">";

    private static final Logger log = LoggerFactory.getLogger(LocalEventPublisher.class);

    private final List<EventHandler> handlers;
    private final InboxRepository inbox;
    private final TransactionTemplate handlerTx;

    public LocalEventPublisher(List<EventHandler> handlers,
                               InboxRepository inbox,
                               PlatformTransactionManager transactionManager) {
        this.handlers = handlers;
        this.inbox = inbox;
        this.handlerTx = new TransactionTemplate(transactionManager);
        // Eigene Transaktion je Handler, getrennt von der Relay-Transaktion: Scheitert der Handler,
        // rollt nur seine Transaktion zurück (Inbox eingeschlossen). Der Relay vermerkt den Fehler
        // und kann den Eintrag später erneut zustellen.
        this.handlerTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Zustellen an alle Handler des Event-Typs.
     *
     * @throws IllegalStateException wenn mindestens ein Handler gescheitert ist; der Relay behandelt
     *                               das wie einen fehlgeschlagenen Zustellversuch.
     */
    public void publish(OutboxEntity event) {
        EventEnvelope envelope = new EventEnvelope(
                event.getId(), event.getType(), event.getAggregateId(), event.getOccurredAt(), event.getPayload());
        RuntimeException failure = null;
        for (EventHandler handler : handlers) {
            if (!handles(handler, envelope.type())) {
                continue;
            }
            try {
                handlerTx.executeWithoutResult(status -> {
                    if (inbox.firstTime(handler.consumerName(), envelope.eventId())) {
                        handler.handle(envelope);
                    } else {
                        log.debug("[EVENTS] {}: {} ({}) bereits verarbeitet",
                                handler.consumerName(), envelope.eventId(), envelope.type());
                    }
                });
            } catch (RuntimeException e) {
                log.warn("[EVENTS] {}: Verarbeitung von {} ({}) fehlgeschlagen: {}",
                        handler.consumerName(), envelope.eventId(), envelope.type(), e.getMessage());
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw new IllegalStateException(
                    "Zustellung von " + envelope.type() + " " + envelope.eventId() + " fehlgeschlagen", failure);
        }
    }

    private static boolean handles(EventHandler handler, String type) {
        return ALL_EVENTS.equals(handler.eventType()) || handler.eventType().equals(type);
    }
}
