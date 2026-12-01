package com.dmnkels.vacationplanner.notifications.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.notifications.application.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/** Benachrichtigungskanal einer Reise (#22, #28): lesen = Teilnehmer; Zustellung per Web Push folgt mit #28. */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    public List<NotificationResponse> listNotifications(@PathVariable UUID tripId, Principal principal) {
        return service.list(tripId, CurrentUser.id(principal)).stream().map(NotificationResponse::from).toList();
    }
}
