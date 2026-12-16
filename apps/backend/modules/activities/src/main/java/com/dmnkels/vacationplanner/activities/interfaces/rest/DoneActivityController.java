package com.dmnkels.vacationplanner.activities.interfaces.rest;

import com.dmnkels.vacationplanner.activities.application.ActivityDoneService;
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

/** „Erledigt“ je Aktivität (#222): lesen = Teilnehmer, abhaken = EDITOR oder OWNER. Gilt für alle gemeinsam. */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/done-activities")
public class DoneActivityController {

    private final ActivityDoneService done;
    private final TripAccess access;

    public DoneActivityController(ActivityDoneService done, TripAccess access) {
        this.done = done;
        this.access = access;
    }

    @GetMapping
    public List<UUID> list(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return List.copyOf(done.doneIds(tripId));
    }

    @PutMapping("/{activityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markDone(@PathVariable UUID tripId, @PathVariable UUID activityId, Principal principal) {
        UUID userId = CurrentUser.id(principal);
        access.requireEdit(tripId, userId);
        done.setDone(tripId, activityId, userId, true);
    }

    @DeleteMapping("/{activityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markOpen(@PathVariable UUID tripId, @PathVariable UUID activityId, Principal principal) {
        UUID userId = CurrentUser.id(principal);
        access.requireEdit(tripId, userId);
        done.setDone(tripId, activityId, userId, false);
    }
}
