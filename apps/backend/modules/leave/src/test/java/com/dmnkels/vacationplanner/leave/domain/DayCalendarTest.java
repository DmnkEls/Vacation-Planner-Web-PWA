package com.dmnkels.vacationplanner.leave.domain;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DayCalendarTest {

    private static final LeaveSettings FULL_WEEK = new LeaveSettings(UUID.randomUUID(), 2027, 30,
            EnumSet.range(MONDAY, FRIDAY), null);
    private static final LocalDate MONDAY_1ST = LocalDate.of(2027, 3, 1);

    @Test
    void zaehltArbeitstageOhneFeiertagUndOhneSperrtag() {
        // 1.3. bis 7.3.2027: Montag bis Freitag; der 4.3. ist Feiertag, der 5.3. gesperrt.
        DayCalendar calendar = DayCalendar.of(MONDAY_1ST, LocalDate.of(2027, 3, 7), y -> FULL_WEEK,
                Map.of(LocalDate.of(2027, 3, 4), "Testfeiertag"), Set.of(LocalDate.of(2027, 3, 5)), Set.of());

        // Montag, Dienstag und Mittwoch; der Feiertag und der Sperrtag kosten nichts, das Wochenende eh nicht.
        assertThat(calendar.leaveDays(MONDAY_1ST, LocalDate.of(2027, 3, 7))).isEqualTo(3);
        assertThat(calendar.leaveDays(LocalDate.of(2027, 3, 2), LocalDate.of(2027, 3, 3))).isEqualTo(2);
        // Tage außerhalb des Kalenders zählen nicht.
        assertThat(calendar.leaveDays(LocalDate.of(2026, 1, 1), LocalDate.of(2028, 12, 31))).isEqualTo(3);
    }

    @Test
    void einTagBrauchtNurDannEinenUrlaubstagWennErEinFreierArbeitstagWaere() {
        DayCalendar calendar = DayCalendar.of(MONDAY_1ST, LocalDate.of(2027, 3, 7), y -> FULL_WEEK,
                Map.of(LocalDate.of(2027, 3, 4), "Testfeiertag"), Set.of(LocalDate.of(2027, 3, 5)),
                Set.of(LocalDate.of(2027, 3, 2)));

        assertThat(calendar.get(MONDAY_1ST).needsLeave()).isTrue();
        assertThat(calendar.get(LocalDate.of(2027, 3, 2)).needsLeave()).isFalse(); // schon verplant
        assertThat(calendar.get(LocalDate.of(2027, 3, 2)).isAvailable()).isFalse();
        assertThat(calendar.get(LocalDate.of(2027, 3, 3)).isAvailable()).isTrue();
        assertThat(calendar.get(LocalDate.of(2027, 3, 4)).needsLeave()).isFalse(); // Feiertag
        assertThat(calendar.get(LocalDate.of(2027, 3, 4)).holidaySavesLeave()).isTrue();
        assertThat(calendar.get(LocalDate.of(2027, 3, 5)).needsLeave()).isFalse(); // gesperrt
        assertThat(calendar.get(LocalDate.of(2027, 3, 5)).isAvailable()).isFalse();
        assertThat(calendar.get(LocalDate.of(2027, 3, 6)).needsLeave()).isFalse(); // Samstag
        assertThat(calendar.get(LocalDate.of(2027, 3, 6)).isAvailable()).isTrue();
        assertThat(calendar.get(LocalDate.of(2027, 3, 6)).workingDay()).isFalse();
        assertThat(calendar.size()).isEqualTo(7);
        assertThat(calendar.firstDate()).isEqualTo(MONDAY_1ST);
        assertThat(calendar.lastDate()).isEqualTo(LocalDate.of(2027, 3, 7));
        assertThat(calendar.days()).hasSize(7);
    }

    @Test
    void einSonntagsfeiertagErspartKeinenUrlaubstag() {
        DayCalendar calendar = DayCalendar.of(MONDAY_1ST, LocalDate.of(2027, 3, 7), y -> FULL_WEEK,
                Map.of(LocalDate.of(2027, 3, 7), "Sonntagsfeiertag"), Set.of(), Set.of());

        DayCalendar.Day sunday = calendar.get(LocalDate.of(2027, 3, 7));
        assertThat(sunday.holiday()).isEqualTo("Sonntagsfeiertag");
        assertThat(sunday.holidaySavesLeave()).isFalse();
    }

    @Test
    void dieArbeitswocheKommtAusDenEinstellungenJeJahr() {
        LeaveSettings samstags = new LeaveSettings(UUID.randomUUID(), 2027, 30, EnumSet.of(MONDAY, SATURDAY), null);
        DayCalendar calendar = DayCalendar.of(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 2),
                y -> y == 2027 ? samstags : FULL_WEEK, Map.of(), Set.of(), Set.of());

        assertThat(calendar.get(LocalDate.of(2026, 12, 31)).workingDay()).isTrue(); // Donnerstag, Vollzeit
        assertThat(calendar.get(LocalDate.of(2027, 1, 1)).workingDay()).isFalse(); // Freitag, arbeitet samstags
        assertThat(calendar.get(LocalDate.of(2027, 1, 2)).workingDay()).isTrue(); // Samstag
        assertThat(calendar.get(LocalDate.of(2027, 1, 2)).year()).isEqualTo(2027);
    }

    @Test
    void einZeitraumRueckwaertsWirdAbgelehnt() {
        assertThatThrownBy(() -> DayCalendar.of(LocalDate.of(2027, 3, 7), MONDAY_1ST, y -> FULL_WEEK, Map.of(),
                Set.of(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ende");
    }
}
