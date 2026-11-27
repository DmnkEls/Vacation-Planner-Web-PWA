package com.dmnkels.vacationplanner.integrations.holiday;

import de.focus_shift.jollyday.core.Holiday;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Gegen bekannte Feiertage 2027 gerechnet (Ostersonntag 2027: 28. März). */
class HolidayServiceTest {

    private final HolidayService service = new HolidayService();

    private static Map<LocalDate, Holiday> byDate(List<Holiday> holidays) {
        return holidays.stream().collect(Collectors.toMap(Holiday::getDate, Function.identity()));
    }

    @Test
    void nationwideHolidaysComeInGermanAndSorted() {
        Map<LocalDate, Holiday> holidays = byDate(service.holidays(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), null));

        assertThat(holidays).containsKeys(
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 26), LocalDate.of(2027, 3, 29),
                LocalDate.of(2027, 5, 1), LocalDate.of(2027, 5, 6), LocalDate.of(2027, 5, 17),
                LocalDate.of(2027, 10, 3), LocalDate.of(2027, 12, 25), LocalDate.of(2027, 12, 26));
        assertThat(HolidayService.name(holidays.get(LocalDate.of(2027, 10, 3)))).isEqualTo("Tag der Deutschen Einheit");
        assertThat(HolidayService.name(holidays.get(LocalDate.of(2027, 5, 1)))).isEqualTo("Tag der Arbeit");
        // Fronleichnam und Allerheiligen gibt es nur in einzelnen Bundesländern
        assertThat(holidays).doesNotContainKeys(LocalDate.of(2027, 5, 27), LocalDate.of(2027, 11, 1));

        List<Holiday> list = service.holidays(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), null);
        assertThat(list).isSorted();
    }

    @Test
    void subdivisionAddsStateSpecificHolidays() {
        List<Holiday> nrw = service.holidays(LocalDate.of(2027, 5, 1), LocalDate.of(2027, 5, 31), "NW");
        List<Holiday> lowerSaxony = service.holidays(LocalDate.of(2027, 5, 1), LocalDate.of(2027, 5, 31), "ni");

        assertThat(byDate(nrw)).containsKeys(LocalDate.of(2027, 5, 17), LocalDate.of(2027, 5, 27));
        assertThat(HolidayService.name(byDate(nrw).get(LocalDate.of(2027, 5, 27)))).isEqualTo("Fronleichnam");
        assertThat(byDate(lowerSaxony)).containsKey(LocalDate.of(2027, 5, 17)).doesNotContainKey(LocalDate.of(2027, 5, 27));
    }

    @Test
    void rangeIsRespected() {
        List<Holiday> holidays = service.holidays(LocalDate.of(2027, 5, 27), LocalDate.of(2027, 5, 27), "nw");

        assertThat(holidays).hasSize(1);
        assertThat(holidays.get(0).getDate()).isEqualTo(LocalDate.of(2027, 5, 27));
    }

    @Test
    void invalidRequestsAreRejected() {
        assertThatThrownBy(() -> service.holidays(LocalDate.of(2027, 5, 2), LocalDate.of(2027, 5, 1), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Bis-Datum");
        assertThatThrownBy(() -> service.holidays(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 6, 1), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("400");
        assertThatThrownBy(() -> service.holidays(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), "xx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unbekanntes Bundesland");
    }
}
