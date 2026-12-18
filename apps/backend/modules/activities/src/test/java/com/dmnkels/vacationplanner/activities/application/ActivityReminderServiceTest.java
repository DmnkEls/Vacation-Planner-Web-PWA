package com.dmnkels.vacationplanner.activities.application;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class ActivityReminderServiceTest {

    private static final LocalDate AUSFLUG = LocalDate.of(2027, 3, 10);
    private static final LocalDate VORTAG = LocalDate.of(2027, 3, 9);

    @Test
    void standardIstAmVortagUm2000() {
        assertThat(ActivityReminderService.isDue(AUSFLUG, VORTAG, LocalTime.of(20, 0), ReminderPrefs.DEFAULT)).isTrue();
        assertThat(ActivityReminderService.isDue(AUSFLUG, VORTAG, LocalTime.of(19, 0), ReminderPrefs.DEFAULT)).isFalse();
    }

    @Test
    void amAusflugsTagUmDieEingestellteUhrzeit() {
        ReminderPrefs amTag = new ReminderPrefs(true, 0, LocalTime.of(7, 30));
        assertThat(ActivityReminderService.isDue(AUSFLUG, AUSFLUG, LocalTime.of(7, 0), amTag)).isTrue();
        assertThat(ActivityReminderService.isDue(AUSFLUG, VORTAG, LocalTime.of(7, 0), amTag)).isFalse();
    }

    @Test
    void zweiTageVorherPasstNurAnDiesemTag() {
        ReminderPrefs zwei = new ReminderPrefs(true, 2, LocalTime.of(18, 0));
        assertThat(ActivityReminderService.isDue(AUSFLUG, LocalDate.of(2027, 3, 8), LocalTime.of(18, 0), zwei)).isTrue();
        assertThat(ActivityReminderService.isDue(AUSFLUG, VORTAG, LocalTime.of(18, 0), zwei)).isFalse();
    }

    @Test
    void ausgeschaltetIstNieFaellig() {
        ReminderPrefs aus = new ReminderPrefs(false, 1, LocalTime.of(20, 0));
        assertThat(ActivityReminderService.isDue(AUSFLUG, VORTAG, LocalTime.of(20, 0), aus)).isFalse();
    }
}
