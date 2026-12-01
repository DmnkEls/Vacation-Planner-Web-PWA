package com.dmnkels.vacationplanner.leave.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * Die Tage eines Zeitraums mit allem, was die Urlaubstage-Planung braucht (#33): Arbeitstag nach Arbeitswoche,
 * Feiertag der Region, Sperrtag und bereits verplanter Urlaubstag. Reines Berechnungsmodell – ohne Spring und
 * ohne Persistenz.
 */
public final class DayCalendar {

    /** Ein Tag des Kalenders. */
    public record Day(LocalDate date, int year, boolean workingDay, String holiday, boolean blocked, boolean taken) {

        /** Nur ein Urlaubstag macht diesen Tag frei: Arbeitstag ohne Feiertag, nicht gesperrt, nicht verplant. */
        public boolean needsLeave() {
            return workingDay && holiday == null && !blocked && !taken;
        }

        /** Der Tag darf in einem neuen Block liegen: nicht gesperrt und nicht schon verplant. */
        public boolean isAvailable() {
            return !blocked && !taken;
        }

        /** Ein Feiertag, der auf einen Arbeitstag fällt, erspart einen Urlaubstag. */
        public boolean holidaySavesLeave() {
            return workingDay && holiday != null;
        }
    }

    private final List<Day> days;
    private final Map<LocalDate, Day> byDate;

    private DayCalendar(List<Day> days) {
        this.days = List.copyOf(days);
        Map<LocalDate, Day> index = new HashMap<>();
        for (Day day : this.days) {
            index.put(day.date(), day);
        }
        this.byDate = Map.copyOf(index);
    }

    /**
     * Baut den Kalender von {@code from} bis {@code to} (einschließlich). Die Einstellungen werden je Jahr
     * nachgeschlagen, damit Zeiträume über den Jahreswechsel mit beiden Regeln rechnen.
     */
    public static DayCalendar of(LocalDate from, LocalDate to, IntFunction<LeaveSettings> settingsByYear,
                                 Map<LocalDate, String> holidays, Set<LocalDate> blocked, Set<LocalDate> taken) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("Das Ende darf nicht vor dem Anfang liegen.");
        }
        List<Day> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            LeaveSettings settings = settingsByYear.apply(date.getYear());
            days.add(new Day(date, date.getYear(), settings.isWorkingDay(date.getDayOfWeek()), holidays.get(date),
                    blocked.contains(date), taken.contains(date)));
        }
        return new DayCalendar(days);
    }

    public List<Day> days() {
        return days;
    }

    public int size() {
        return days.size();
    }

    public Day get(int index) {
        return days.get(index);
    }

    public Day get(LocalDate date) {
        return byDate.get(date);
    }

    public LocalDate firstDate() {
        return days.get(0).date();
    }

    public LocalDate lastDate() {
        return days.get(days.size() - 1).date();
    }

    /**
     * Urlaubstage, die ein Zeitraum kostet: Arbeitstage der Arbeitswoche ohne Feiertag und ohne Sperrtag.
     * Tage außerhalb des Kalenders zählen nicht.
     */
    public long leaveDays(LocalDate from, LocalDate to) {
        LocalDate start = from.isBefore(firstDate()) ? firstDate() : from;
        LocalDate end = to.isAfter(lastDate()) ? lastDate() : to;
        long count = 0;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            Day day = byDate.get(date);
            if (day != null && day.workingDay() && day.holiday() == null && !day.blocked()) {
                count++;
            }
        }
        return count;
    }
}
