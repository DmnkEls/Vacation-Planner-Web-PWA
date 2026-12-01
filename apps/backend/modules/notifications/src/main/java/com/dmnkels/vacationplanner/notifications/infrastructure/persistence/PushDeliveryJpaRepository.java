package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface PushDeliveryJpaRepository extends JpaRepository<PushDeliveryEntity, PushDeliveryEntity.Key> {

    boolean existsByNotificationIdAndEndpoint(UUID notificationId, String endpoint);
}
