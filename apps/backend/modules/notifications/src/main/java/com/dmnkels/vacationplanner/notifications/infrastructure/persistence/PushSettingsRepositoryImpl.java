package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import com.dmnkels.vacationplanner.notifications.domain.PushSettingsRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Repository
@Transactional
public class PushSettingsRepositoryImpl implements PushSettingsRepository {

    private final PushSettingsJpaRepository jpa;

    public PushSettingsRepositoryImpl(PushSettingsJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public boolean isEnabled(UUID tripId, UUID userId) {
        return jpa.findById(new PushSettingsEntity.Key(tripId, userId)).map(PushSettingsEntity::isEnabled).orElse(true);
    }

    @Override
    public void set(UUID tripId, UUID userId, boolean enabled) {
        PushSettingsEntity entity = jpa.findById(new PushSettingsEntity.Key(tripId, userId))
                .orElseGet(() -> new PushSettingsEntity(tripId, userId, enabled));
        entity.setEnabled(enabled);
        jpa.save(entity);
    }
}
