package com.dmnkels.vacationplanner.integrations.holiday;

import com.dmnkels.vacationplanner.common.domain.Holidays;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adapter für den common-Port {@link Holidays} (ADR-0015): dieselbe Bibliothek und dieselben Regeln wie der
 * Feiertag-Endpunkt (#17). Der Dienst nimmt Zeiträume bis 400 Tage – der Port splitzt längere Zeiträume
 * kalenderjahrweise, damit die Urlaubstage-Planung (#33) über den Jahreswechsel rechnen kann.
 */
@Component
public class JollydayHolidays implements Holidays {

    private final HolidayService service;

    public JollydayHolidays(HolidayService service) {
        this.service = service;
    }

    @Override
    public List<com.dmnkels.vacationplanner.common.domain.Holiday> holidays(LocalDate from, LocalDate to, String subdivision) {
        if (to.isBefore(from)) {
            return List.of();
        }
        Map<LocalDate, String> byDate = new LinkedHashMap<>();
        LocalDate cursor = from;
        while (!cursor.isAfter(to)) {
            LocalDate endOfYear = cursor.with(TemporalAdjusters.lastDayOfYear());
            LocalDate chunkEnd = endOfYear.isBefore(to) ? endOfYear : to;
            for (de.focus_shift.jollyday.core.Holiday holiday : service.holidays(cursor, chunkEnd, subdivision)) {
                byDate.putIfAbsent(holiday.getDate(), HolidayService.name(holiday));
            }
            cursor = chunkEnd.plusDays(1);
        }
        List<com.dmnkels.vacationplanner.common.domain.Holiday> result = new ArrayList<>();
        byDate.forEach((date, name) -> result.add(new com.dmnkels.vacationplanner.common.domain.Holiday(date, name)));
        return result;
    }
}
