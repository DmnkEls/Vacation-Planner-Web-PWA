package com.dmnkels.vacationplanner.leave.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface LeaveSettingsJpaRepository extends JpaRepository<LeaveSettingsEntity, LeaveSettingsEntity.Key> {
}
