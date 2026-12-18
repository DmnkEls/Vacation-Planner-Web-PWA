package com.dmnkels.vacationplanner.activities.application;

import java.time.LocalTime;

/** Erinnerungseinstellung einer Person. Ohne gespeicherte Werte gelten die Standardwerte. */
public record ReminderPrefs(boolean enabled, int daysBefore, LocalTime remindAt) {

    public static final ReminderPrefs DEFAULT = new ReminderPrefs(true, 1, LocalTime.of(20, 0));
}
