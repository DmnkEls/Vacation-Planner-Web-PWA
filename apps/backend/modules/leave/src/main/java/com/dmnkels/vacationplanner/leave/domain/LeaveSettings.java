package com.dmnkels.vacationplanner.leave.domain;

import java.time.DayOfWeek;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Kontingent und Arbeitswoche einer Person für ein Jahr (#33): wie viele Urlaubstage sie hat, an welchen
 * Wochentagen sie arbeitet und für welche Region die Feiertage gelten (null = bundesweit).
 */
public record LeaveSettings(UUID userId, int year, int allowanceDays, Set<DayOfWeek> workingDays, String subdivision) {

    public static final int MIN_YEAR = 2000;
    public static final int MAX_YEAR = 2100;
    /** Ohne Einstellungen gerechnetes Kontingent – die Oberfläche weist darauf hin, dass es noch nicht festgelegt ist. */
    public static final int DEFAULT_ALLOWANCE_DAYS = 30;

    public LeaveSettings {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(workingDays, "workingDays");
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new IllegalArgumentException("Das Jahr muss zwischen " + MIN_YEAR + " und " + MAX_YEAR + " liegen.");
        }
        if (allowanceDays < 0 || allowanceDays > 366) {
            throw new IllegalArgumentException("Das Urlaubskontingent muss zwischen 0 und 366 Tagen liegen.");
        }
        if (workingDays.isEmpty()) {
            throw new IllegalArgumentException("Mindestens ein Arbeitstag pro Woche ist nötig.");
        }
        workingDays = Collections.unmodifiableSet(EnumSet.copyOf(workingDays));
        subdivision = normalize(subdivision);
    }

    private static String normalize(String subdivision) {
        if (subdivision == null) {
            return null;
        }
        String trimmed = subdivision.strip().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Standard, solange nichts festgelegt ist: 30 Urlaubstage, Montag bis Freitag, bundesweite Feiertage. */
    public static LeaveSettings defaults(UUID userId, int year) {
        return new LeaveSettings(userId, year, DEFAULT_ALLOWANCE_DAYS,
                EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), null);
    }

    /** Dieselben Regeln für ein anderes Jahr – für Zeitrechnungen über den Jahreswechsel. */
    public LeaveSettings inYear(int otherYear) {
        return new LeaveSettings(userId, otherYear, allowanceDays, workingDays, subdivision);
    }

    public boolean isWorkingDay(DayOfWeek day) {
        return workingDays.contains(day);
    }

    /** Arbeitstage als ISO-Wochentage (1 = Montag … 7 = Sonntag), aufsteigend. */
    public List<Integer> workingDaysAsIsoNumbers() {
        return workingDays.stream().map(DayOfWeek::getValue).sorted().toList();
    }
}
