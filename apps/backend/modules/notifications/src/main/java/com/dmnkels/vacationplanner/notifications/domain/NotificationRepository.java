package com.dmnkels.vacationplanner.notifications.domain;

import java.util.List;
import java.util.UUID;

/** Port: der Benachrichtigungskanal je Reise. */
public interface NotificationRepository {
    Notification save(Notification notification);

    /** Wahr, wenn das Event schon einen Eintrag ausgelöst hat (Zustellung ist at-least-once). */
    boolean existsByEventId(UUID eventId);

    /** Die letzten Einträge der Reise, neueste zuerst. */
    List<Notification> findByTripId(UUID tripId);
}
