package com.dmnkels.vacationplanner.messaging;

import com.dmnkels.vacationplanner.common.outbox.OutboxEntry;
import com.dmnkels.vacationplanner.common.outbox.OutboxRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter für den Outbox-Port. Der Eintrag wird in der Transaktion des Aufrufers geschrieben;
 * {@code MANDATORY} stellt sicher, dass nie ein Event ohne zugehörige Geschäftsänderung (und
 * umgekehrt) entsteht.
 */
@Repository
public class OutboxRepositoryImpl implements OutboxRepository {

    private final OutboxJpaRepository jpa;

    public OutboxRepositoryImpl(OutboxJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(OutboxEntry entry) {
        jpa.save(new OutboxEntity(entry.id(), entry.type(), entry.aggregateId(), entry.payload(), entry.occurredAt()));
    }
}
