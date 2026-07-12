package com.dmnkels.vacationplanner.messaging;

import com.dmnkels.vacationplanner.common.outbox.OutboxEntry;
import com.dmnkels.vacationplanner.common.outbox.OutboxRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Adapter für den Outbox-Port. Speichert Einträge in derselben Transaktion wie der
 * Aufrufer ( TripService @Transactional ) → Propagation.MANDATORY wäre strenger,
 * REQUIRED reicht hier und macht Tests einfacher.
 */
@Repository
public class OutboxRepositoryImpl implements OutboxRepository {

    private final OutboxJpaRepository jpa;

    public OutboxRepositoryImpl(OutboxJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void append(OutboxEntry entry) {
        OutboxEntity e = new OutboxEntity(UUID.randomUUID(), entry.type(), entry.payload(), entry.occurredAt());
        jpa.save(e);
    }

    public java.util.List<OutboxEntity> unpublished() {
        return jpa.findTop50ByPublishedFalseOrderByCreatedAtAsc();
    }

    public OutboxEntity save(OutboxEntity e) {
        return jpa.save(e);
    }

    public long count() {
        return jpa.count();
    }
}
