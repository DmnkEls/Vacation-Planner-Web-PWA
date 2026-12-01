package com.dmnkels.vacationplanner.deadlines.interfaces.rest;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Erinnerungs-Abstände in Tagen vor der Frist; gleiche Regeln wie {@code ReminderSettings} im Domain-Modul. */
public record ReminderSettingsRequest(
        @NotEmpty(message = "daysBefore darf nicht leer sein.")
        @Size(max = 5, message = "Höchstens 5 Abstände sind möglich.")
        List<@NotNull(message = "Jeder Abstand braucht eine Zahl.") @Min(value = 1, message = "Mind. 1 Tag.") @Max(value = 365, message = "Max. 365 Tage.") Integer> daysBefore) {

    public ReminderSettingsRequest {
        if (daysBefore != null) {
            daysBefore = daysBefore.stream().filter(java.util.Objects::nonNull).toList();
        }
    }
}
