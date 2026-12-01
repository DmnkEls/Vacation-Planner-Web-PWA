package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface NotificationJpaRepository extends JpaRepository<NotificationEntity, UUID> {
    Optional<NotificationEntity> findByEventId(UUID eventId);

    List<NotificationEntity> findTop100ByTripIdOrderByCreatedAtDescIdDesc(UUID tripId);
}
