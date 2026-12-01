package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import com.dmnkels.vacationplanner.notifications.domain.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Schreib- und Lese-Seite des Benachrichtigungskanals (#22): Einträge je Reise, neueste zuerst; lesen = Teilnehmer. */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final TripAccess access;

    public NotificationService(NotificationRepository notifications, TripAccess access) {
        this.notifications = notifications;
        this.access = access;
    }

    @Transactional
    public Notification store(Notification notification) {
        if (notifications.existsByEventId(notification.eventId())) {
            return notifications.findByTripId(notification.tripId()).stream()
                    .filter(n -> notification.eventId().equals(n.eventId())).findFirst().orElseThrow();
        }
        return notifications.save(notification);
    }

    @Transactional(readOnly = true)
    public List<Notification> list(UUID tripId, UUID userId) {
        access.requireView(tripId, userId);
        return notifications.findByTripId(tripId);
    }
}
