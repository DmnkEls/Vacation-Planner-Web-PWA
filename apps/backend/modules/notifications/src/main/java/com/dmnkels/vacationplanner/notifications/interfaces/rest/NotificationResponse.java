package com.dmnkels.vacationplanner.notifications.interfaces.rest;

import com.dmnkels.vacationplanner.notifications.domain.Notification;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Ein Eintrag im Benachrichtigungskanal einer Reise; Texte sind fertig formuliert. */
public record NotificationResponse(
        UUID id,
        UUID tripId,
        String type,
        String title,
        String body,
        LocalDate dueOn,
        BigDecimal amount,
        String currency,
        Instant createdAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.id(), n.tripId(), n.type(), n.title(), n.body(), n.dueOn(), n.amount(),
                n.currency(), n.createdAt());
    }
}
