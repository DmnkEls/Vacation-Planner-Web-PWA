package com.dmnkels.vacationplanner.deadlines.domain;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/**
 * Erinnerungs-Abstände einer Reise in Tagen vor der Frist (#22); Standard 7 und 2. Höchstens
 * {@value #MAX_ENTRIES} Abstände zwischen 1 und {@value #MAX_DAYS} Tagen, keiner doppelt, absteigend sortiert.
 */
public record ReminderSettings(List<Integer> daysBefore) {
    public static final ReminderSettings DEFAULT = new ReminderSettings(List.of(7, 2));
    public static final int MAX_ENTRIES = 5;
    public static final int MAX_DAYS = 365;

    public ReminderSettings {
        if (daysBefore == null || daysBefore.isEmpty()) {
            throw new IllegalArgumentException("Mindestens ein Abstand in Tagen ist nötig.");
        }
        if (daysBefore.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("Höchstens " + MAX_ENTRIES + " Abstände sind möglich.");
        }
        for (Integer days : daysBefore) {
            if (days == null || days < 1 || days > MAX_DAYS) {
                throw new IllegalArgumentException("Jeder Abstand liegt zwischen 1 und " + MAX_DAYS + " Tagen.");
            }
        }
        if (new HashSet<>(daysBefore).size() != daysBefore.size()) {
            throw new IllegalArgumentException("Abstände dürfen nicht doppelt vorkommen.");
        }
        daysBefore = daysBefore.stream().sorted(Comparator.reverseOrder()).toList();
    }
}
