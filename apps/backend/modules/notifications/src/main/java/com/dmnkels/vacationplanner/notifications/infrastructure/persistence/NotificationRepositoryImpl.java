package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import com.dmnkels.vacationplanner.notifications.domain.Notification;
import com.dmnkels.vacationplanner.notifications.domain.NotificationRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class NotificationRepositoryImpl implements NotificationRepository {

    private final NotificationJpaRepository jpa;

    public NotificationRepositoryImpl(NotificationJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Notification save(Notification notification) {
        NotificationEntity entity = new NotificationEntity(notification.id(), notification.eventId(),
                notification.tripId(), notification.type(), notification.title(), notification.body(),
                notification.dueOn(), notification.amount(), notification.currency(), notification.createdAt());
        return toDomain(jpa.save(entity));
    }

    @Override
    public boolean existsByEventId(UUID eventId) {
        return jpa.findByEventId(eventId).isPresent();
    }

    @Override
    public List<Notification> findByTripId(UUID tripId) {
        return jpa.findTop100ByTripIdOrderByCreatedAtDescIdDesc(tripId).stream().map(NotificationRepositoryImpl::toDomain).toList();
    }

    private static Notification toDomain(NotificationEntity e) {
        return new Notification(e.getId(), e.getEventId(), e.getTripId(), e.getType(), e.getTitle(), e.getBody(),
                e.getDueOn(), e.getAmount(), e.getCurrency(), e.getCreatedAt());
    }
}
