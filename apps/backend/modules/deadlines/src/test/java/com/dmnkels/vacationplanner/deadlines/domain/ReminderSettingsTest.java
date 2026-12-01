package com.dmnkels.vacationplanner.deadlines.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReminderSettingsTest {

    @Test
    void abstaendeWerdenAbsteigendSortiert() {
        assertThat(new ReminderSettings(List.of(2, 14, 7)).daysBefore()).containsExactly(14, 7, 2);
        assertThat(ReminderSettings.DEFAULT.daysBefore()).containsExactly(7, 2);
    }

    @Test
    void leereDoppelteUndUnmoeglicheAbstaendeWerdenAbgelehnt() {
        assertThatThrownBy(() -> new ReminderSettings(List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Mindestens");
        assertThatThrownBy(() -> new ReminderSettings(List.of(7, 7)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("doppelt");
        assertThatThrownBy(() -> new ReminderSettings(List.of(0, 7)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("zwischen 1 und 365");
        assertThatThrownBy(() -> new ReminderSettings(List.of(366)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReminderSettings(List.of(1, 2, 3, 4, 5, 6)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Höchstens 5");
    }
}
