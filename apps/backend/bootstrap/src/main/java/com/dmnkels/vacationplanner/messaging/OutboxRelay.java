package com.dmnkels.vacationplanner.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Outbox-Relay: pollt periodisch unpublizierte Outbox-Einträge, publiziert sie an
 * NATS und markiert sie als gesendet. Bei Fehlern wird attempts hochgezählt
 * (Begrenzung/max-retries optional).
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int MAX_ATTEMPTS = 5;

    private final OutboxRepositoryImpl outbox;
    private final NatsPublisher publisher;

    public OutboxRelay(OutboxRepositoryImpl outbox, NatsPublisher publisher) {
        this.outbox = outbox;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:2000}")
    public void drain() {
        List<OutboxEntity> pending = outbox.unpublished();
        if (pending.isEmpty()) {
            return;
        }
        log.debug("[OUTBOX] {} unveröffentlichte Events – publish…", pending.size());
        for (OutboxEntity e : pending) {
            if (e.getAttempts() >= MAX_ATTEMPTS) {
                log.warn("[OUTBOX] Event {} nach {} Versuchen aufgegeben (Typ={})",
                        e.getId(), e.getAttempts(), e.getType());
                continue;
            }
            try {
                publisher.publish(e.getType(), e.getPayload(), e.getId().toString());
                e.setPublished(true);
                e.setPublishedAt(Instant.now());
                outbox.save(e);
            } catch (Exception ex) {
                e.setAttempts(e.getAttempts() + 1);
                outbox.save(e);
                log.warn("[OUTBOX] Publish fehlgeschlagen für {} (Versuch {}): {}",
                        e.getId(), e.getAttempts(), ex.getMessage());
            }
        }
    }
}
