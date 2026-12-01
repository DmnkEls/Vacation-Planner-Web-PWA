package com.dmnkels.vacationplanner.leave.infrastructure.persistence;

import com.dmnkels.vacationplanner.leave.domain.LeaveEntry;
import com.dmnkels.vacationplanner.leave.domain.LeaveEntryRepository;
import com.dmnkels.vacationplanner.leave.domain.LeaveKind;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Bewahrt die selbst eingetragenen Tage; jeder Zugriff ist an die Person gebunden. */
@Repository
@Transactional
public class LeaveEntryRepositoryImpl implements LeaveEntryRepository {

    private final LeaveEntryJpaRepository jpa;

    public LeaveEntryRepositoryImpl(LeaveEntryJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<LeaveEntry> find(UUID userId, LocalDate date) {
        return jpa.findByUserIdAndDate(userId, date).map(LeaveEntryRepositoryImpl::toDomain);
    }

    @Override
    public Optional<LeaveEntry> find(UUID id, UUID userId) {
        return jpa.findByIdAndUserId(id, userId).map(LeaveEntryRepositoryImpl::toDomain);
    }

    @Override
    public List<LeaveEntry> findByUser(UUID userId, LocalDate from, LocalDate to) {
        return jpa.findByUserIdAndDateBetweenOrderByDateAsc(userId, from, to).stream()
                .map(LeaveEntryRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public LeaveEntry save(LeaveEntry entry) {
        return toDomain(jpa.save(new LeaveEntryEntity(entry.id(), entry.userId(), entry.date(), entry.kind().name(),
                entry.note())));
    }

    @Override
    public boolean delete(UUID id, UUID userId) {
        LeaveEntryEntity entity = jpa.findByIdAndUserId(id, userId).orElse(null);
        if (entity == null) {
            return false;
        }
        jpa.delete(entity);
        return true;
    }

    private static LeaveEntry toDomain(LeaveEntryEntity entity) {
        return new LeaveEntry(entity.getId(), entity.getUserId(), entity.getDate(), LeaveKind.valueOf(entity.getKind()),
                entity.getNote());
    }
}
