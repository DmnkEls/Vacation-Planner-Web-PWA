package com.dmnkels.vacationplanner.notifications.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.notifications.application.PushService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

/**
 * „Push für diese Reise“ je Teilnehmer (#28): eine persönliche Einstellung, die jeder Teilnehmer für sich ändert –
 * Betrachter genauso wie Bearbeiter. Fehlt die Einstellung, ist sie an.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/notifications/settings")
public class NotificationSettingsController {

    private final PushService service;

    public NotificationSettingsController(PushService service) {
        this.service = service;
    }

    public record NotificationSettingsRequest(Boolean enabled) {
    }

    public record NotificationSettingsResponse(boolean enabled) {
    }

    @GetMapping
    public NotificationSettingsResponse getNotificationSettings(@PathVariable UUID tripId, Principal principal) {
        return new NotificationSettingsResponse(service.settings(tripId, CurrentUser.id(principal)).enabled());
    }

    @PutMapping
    public NotificationSettingsResponse updateNotificationSettings(@PathVariable UUID tripId,
                                                                    @RequestBody NotificationSettingsRequest request,
                                                                    Principal principal) {
        if (request == null || request.enabled() == null) {
            throw new IllegalArgumentException("enabled fehlt.");
        }
        return new NotificationSettingsResponse(
                service.setSettings(tripId, CurrentUser.id(principal), request.enabled()).enabled());
    }
}
