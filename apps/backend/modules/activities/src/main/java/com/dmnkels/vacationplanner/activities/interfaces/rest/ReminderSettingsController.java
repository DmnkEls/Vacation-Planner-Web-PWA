package com.dmnkels.vacationplanner.activities.interfaces.rest;

import com.dmnkels.vacationplanner.activities.application.ReminderPrefs;
import com.dmnkels.vacationplanner.activities.application.ReminderSettingsService;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/** Erinnerungen an Ausflüge und Touren für die eigene Person: Schalter, Vorlauf in Tagen und Uhrzeit. */
@RestController
@RequestMapping("/api/v1/reminder-settings")
public class ReminderSettingsController {

    private final ReminderSettingsService settings;

    public ReminderSettingsController(ReminderSettingsService settings) {
        this.settings = settings;
    }

    /** Uhrzeit als „HH:mm“, nur volle Stunden, weil der Lauf stündlich ist. */
    public record ReminderSettingsRequest(Boolean enabled, Integer daysBefore, String remindAt) {
    }

    public record ReminderSettingsResponse(boolean enabled, int daysBefore, String remindAt) {
    }

    @GetMapping
    public ReminderSettingsResponse get(Principal principal) {
        return view(settings.get(CurrentUser.id(principal)));
    }

    @PutMapping
    public ReminderSettingsResponse update(@RequestBody ReminderSettingsRequest request, Principal principal) {
        if (request == null || request.enabled() == null || request.daysBefore() == null || request.remindAt() == null) {
            throw new IllegalArgumentException("enabled, daysBefore und remindAt fehlen.");
        }
        LocalTime time;
        try {
            time = LocalTime.parse(request.remindAt());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Die Uhrzeit muss im Format HH:mm angegeben werden.");
        }
        return view(settings.save(CurrentUser.id(principal), request.enabled(), request.daysBefore(), time));
    }

    private static ReminderSettingsResponse view(ReminderPrefs prefs) {
        return new ReminderSettingsResponse(prefs.enabled(), prefs.daysBefore(), prefs.remindAt().toString().substring(0, 5));
    }
}
