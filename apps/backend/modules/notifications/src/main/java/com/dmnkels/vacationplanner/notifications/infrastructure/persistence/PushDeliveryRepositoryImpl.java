package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import com.dmnkels.vacationplanner.notifications.domain.PushDeliveryRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Repository
@Transactional
public class PushDeliveryRepositoryImpl implements PushDeliveryRepository {

    private final PushDeliveryJpaRepository jpa;

    public PushDeliveryRepositoryImpl(PushDeliveryJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public boolean exists(UUID notificationId, String endpoint) {
        return jpa.existsByNotificationIdAndEndpoint(notificationId, endpoint);
    }

    @Override
    public void save(PushDelivery delivery) {
        jpa.save(new PushDeliveryEntity(delivery.notificationId(), delivery.endpoint(), delivery.status(),
                delivery.responseCode(), delivery.detail(), Instant.now()));
    }
}
