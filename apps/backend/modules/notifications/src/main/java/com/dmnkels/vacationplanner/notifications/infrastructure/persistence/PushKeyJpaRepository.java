package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PushKeyJpaRepository extends JpaRepository<PushKeyEntity, Short> {
}
