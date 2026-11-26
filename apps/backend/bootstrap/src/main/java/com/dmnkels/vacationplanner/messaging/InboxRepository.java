package com.dmnkels.vacationplanner.messaging;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Inbox für idempotente Konsumenten: pro Konsument wird jede Event-ID höchstens einmal
 * „verbraucht". Muss in derselben Transaktion laufen wie der Handler – scheitert der Handler,
 * wird auch der Inbox-Eintrag zurückgerollt und die Nachricht erneut zugestellt.
 */
@Repository
public class InboxRepository {

    @PersistenceContext
    private EntityManager em;

    /** @return true, wenn die Kombination neu ist (Handler ausführen); false bei Duplikat. */
    public boolean firstTime(String consumer, UUID eventId) {
        int rows = em.createNativeQuery("""
                        INSERT INTO messaging.processed_events (consumer, event_id)
                        VALUES (:consumer, :eventId)
                        ON CONFLICT DO NOTHING
                        """)
                .setParameter("consumer", consumer)
                .setParameter("eventId", eventId)
                .executeUpdate();
        return rows == 1;
    }
}
