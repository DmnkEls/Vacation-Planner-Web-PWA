package com.dmnkels.vacationplanner.deadlines.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import jakarta.validation.Valid;
import com.dmnkels.vacationplanner.deadlines.application.DeadlineService;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineRef;
import com.dmnkels.vacationplanner.deadlines.domain.ReminderSettings;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

/**
 * Fristenliste (#22): lesen = Teilnehmer; Häkchen und Erinnerungs-Abstände = OWNER/EDITOR.
 * {@code GET /api/v1/deadlines} liefert die Fristen aller Reisen des Nutzers.
 */
@RestController
@RequestMapping("/api/v1")
public class DeadlineController {

    private final DeadlineService service;

    public DeadlineController(DeadlineService service) {
        this.service = service;
    }

    @GetMapping("/trips/{tripId}/deadlines")
    public DeadlinesResponse listDeadlines(@PathVariable UUID tripId, Principal principal) {
        return DeadlinesResponse.from(service.list(tripId, CurrentUser.id(principal)));
    }

    @GetMapping("/deadlines")
    public DeadlineOverviewResponse listAll(Principal principal) {
        return DeadlineOverviewResponse.from(service.listAll(CurrentUser.id(principal)));
    }

    @PutMapping("/trips/{tripId}/deadlines/settings")
    public DeadlinesResponse updateSettings(@PathVariable UUID tripId,
                                            @RequestBody @Valid ReminderSettingsRequest req, Principal principal) {
        ReminderSettings settings = new ReminderSettings(req.daysBefore());
        return DeadlinesResponse.from(service.updateSettings(tripId, settings, CurrentUser.id(principal)));
    }

    @PutMapping("/trips/{tripId}/deadlines/{kind}/{referenceId}")
    public DeadlinesResponse setDone(@PathVariable UUID tripId, @PathVariable String kind,
                                     @PathVariable UUID referenceId, @RequestBody @Valid DoneRequest req,
                                     Principal principal) {
        return DeadlinesResponse.from(
                service.setDone(tripId, new DeadlineRef(kind, referenceId), req.done(), CurrentUser.id(principal)));
    }
}
