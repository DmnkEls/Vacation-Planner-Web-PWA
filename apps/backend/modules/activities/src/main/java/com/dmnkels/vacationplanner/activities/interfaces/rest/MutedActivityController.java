package com.dmnkels.vacationplanner.activities.interfaces.rest;

import com.dmnkels.vacationplanner.activities.application.ActivityReminderService;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * Ausflug-Erinnerungen abschalten (PUT) oder wieder einschalten (DELETE). Lesen: Teilnehmer; ändern: EDITOR oder OWNER.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/muted-activities")
public class MutedActivityController {

    private final ActivityReminderService reminders;
    private final TripAccess access;

    public MutedActivityController(ActivityReminderService reminders, TripAccess access) {
        this.reminders = reminders;
        this.access = access;
    }

    @GetMapping
    public List<UUID> list(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return List.copyOf(reminders.mutedIds(tripId));
    }

    @PutMapping("/{activityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mute(@PathVariable UUID tripId, @PathVariable UUID activityId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        reminders.setMuted(tripId, activityId, true);
    }

    @DeleteMapping("/{activityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unmute(@PathVariable UUID tripId, @PathVariable UUID activityId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        reminders.setMuted(tripId, activityId, false);
    }
}
