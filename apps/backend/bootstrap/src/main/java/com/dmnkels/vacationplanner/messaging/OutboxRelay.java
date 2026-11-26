package com.dmnkels.vacationplanner.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

/**
 * Outbox-Relay: pollt periodisch fällige Outbox-Einträge, stellt sie zu und markiert sie als
 * gesendet (ADR-0009). Die Zustellung übernimmt der {@link LocalEventPublisher} prozessintern
 * (ADR-0014).
 *
 * <ul>
 *   <li>{@code FOR UPDATE SKIP LOCKED}: mehrere Instanzen teilen sich die Arbeit ohne Duplikate.
 *   <li>Fehler: exponentieller Backoff (max. 5 Minuten) – der Eintrag blockiert andere nicht.
 *   <li>Nach {@code max-attempts} Fehlversuchen wird er als „dead" markiert und laut geloggt.
 *       Die Obergrenze ist bewusst hoch, damit ein längerer Fehler keinen Events kostet.
 * </ul>
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final long MAX_BACKOFF_SECONDS = 300;

    private final OutboxJpaRepository outbox;
    private final LocalEventPublisher publisher;
    private final TransactionTemplate tx;
    private final int maxAttempts;
    private final int batchSize;

    public OutboxRelay(OutboxJpaRepository outbox,
                       LocalEventPublisher publisher,
                       PlatformTransactionManager transactionManager,
                       @Value("${app.outbox.max-attempts:20}") int maxAttempts,
                       @Value("${app.outbox.batch-size:50}") int batchSize) {
        this.outbox = outbox;
        this.publisher = publisher;
        this.tx = new TransactionTemplate(transactionManager);
        this.maxAttempts = maxAttempts;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:2000}")
    public void drain() {
        try {
            tx.executeWithoutResult(status -> publishBatch());
        } catch (Exception e) {
            log.warn("[OUTBOX] Relay-Lauf fehlgeschlagen: {}", e.getMessage());
        }
    }

    private void publishBatch() {
        List<OutboxEntity> pending = outbox.lockNextBatch(batchSize);
        if (pending.isEmpty()) {
            return;
        }
        log.debug("[OUTBOX] {} fällige Events – zustellen…", pending.size());
        for (OutboxEntity e : pending) {
            try {
                publisher.publish(e);
                e.setPublished(true);
                e.setPublishedAt(Instant.now());
                e.setLastError(null);
            } catch (Exception ex) {
                recordFailure(e, ex);
            }
            outbox.save(e);
        }
    }

    private void recordFailure(OutboxEntity e, Exception ex) {
        int attempts = e.getAttempts() + 1;
        e.setAttempts(attempts);
        e.setLastError(truncate(String.valueOf(ex.getMessage())));
        long backoff = Math.min(MAX_BACKOFF_SECONDS, 1L << Math.min(attempts, 8));
        e.setNextAttemptAt(Instant.now().plusSeconds(backoff));
        if (attempts >= maxAttempts) {
            e.setDead(true);
            log.error("[OUTBOX] Event {} (Typ={}) nach {} Versuchen aufgegeben (dead): {}",
                    e.getId(), e.getType(), attempts, ex.getMessage());
        } else {
            log.warn("[OUTBOX] Zustellung fehlgeschlagen für {} (Versuch {}, nächster in {}s): {}",
                    e.getId(), attempts, backoff, ex.getMessage());
        }
    }

    private static String truncate(String s) {
        return s.length() <= 1000 ? s : s.substring(0, 1000);
    }
}
