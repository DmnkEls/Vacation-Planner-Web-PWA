package com.dmnkels.vacationplanner.messaging;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface OutboxJpaRepository extends JpaRepository<OutboxEntity, UUID> {

    /**
     * Holt die nächsten fälligen Einträge und sperrt sie für andere Relay-Instanzen
     * ({@code SKIP LOCKED}): mehrere Backend-Instanzen publizieren nichts doppelt, und
     * Einträge im Backoff oder im Dead-Letter-Zustand blockieren das Fenster nicht.
     * Muss in einer Transaktion laufen.
     */
    @Query(value = """
            SELECT * FROM messaging.outbox_events
             WHERE published = FALSE AND dead = FALSE AND next_attempt_at <= now()
             ORDER BY created_at
             LIMIT :limit
             FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEntity> lockNextBatch(@Param("limit") int limit);

    long countByDeadTrue();
}
