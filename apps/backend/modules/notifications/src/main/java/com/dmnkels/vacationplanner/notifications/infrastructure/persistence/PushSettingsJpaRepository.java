package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface PushSettingsJpaRepository extends JpaRepository<PushSettingsEntity, PushSettingsEntity.Key> {
}
