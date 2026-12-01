package com.dmnkels.vacationplanner.leave.domain;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeaveSettingsTest {

    private static final UUID USER = UUID.randomUUID();

    @Test
    void dieRegionWirdNormalisiertUndLeerHeisstBundesweit() {
        assertThat(new LeaveSettings(USER, 2027, 30, Set.of(MONDAY), " NW ").subdivision()).isEqualTo("nw");
        assertThat(new LeaveSettings(USER, 2027, 30, Set.of(MONDAY), "  ").subdivision()).isNull();
        assertThat(new LeaveSettings(USER, 2027, 30, Set.of(MONDAY), null).subdivision()).isNull();
    }

    @Test
    void dieArbeitstageSindUnveraenderlichUndAufsteigendAlsIsoNummern() {
        LeaveSettings settings = new LeaveSettings(USER, 2027, 30, Set.of(FRIDAY, MONDAY, SUNDAY), null);

        assertThat(settings.workingDaysAsIsoNumbers()).containsExactly(1, 5, 7);
        assertThat(settings.isWorkingDay(MONDAY)).isTrue();
        assertThat(settings.isWorkingDay(DayOfWeek.TUESDAY)).isFalse();
        assertThatThrownBy(() -> settings.workingDays().add(DayOfWeek.TUESDAY))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void ungueltigeEinstellungenWerdenAbgelehnt() {
        assertThatThrownBy(() -> new LeaveSettings(USER, 1999, 30, Set.of(MONDAY), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Jahr");
        assertThatThrownBy(() -> new LeaveSettings(USER, 2101, 30, Set.of(MONDAY), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Jahr");
        assertThatThrownBy(() -> new LeaveSettings(USER, 2027, -1, Set.of(MONDAY), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("0 und 366");
        assertThatThrownBy(() -> new LeaveSettings(USER, 2027, 367, Set.of(MONDAY), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("0 und 366");
        assertThatThrownBy(() -> new LeaveSettings(USER, 2027, 30, Set.of(), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Arbeitstag");
    }

    @Test
    void derStandardIstMontagBisFreitagMit30Tagen() {
        LeaveSettings defaults = LeaveSettings.defaults(USER, 2027);

        assertThat(defaults.allowanceDays()).isEqualTo(LeaveSettings.DEFAULT_ALLOWANCE_DAYS);
        assertThat(defaults.workingDaysAsIsoNumbers()).containsExactly(1, 2, 3, 4, 5);
        assertThat(defaults.subdivision()).isNull();
    }

    @Test
    void dieselbenRegelnGeltenFuerEinAnderesJahr() {
        LeaveSettings settings = new LeaveSettings(USER, 2027, 28, EnumSet.range(MONDAY, FRIDAY), "nw");

        LeaveSettings nextYear = settings.inYear(2028);

        assertThat(nextYear.year()).isEqualTo(2028);
        assertThat(nextYear.allowanceDays()).isEqualTo(28);
        assertThat(nextYear.workingDays()).isEqualTo(settings.workingDays());
        assertThat(nextYear.subdivision()).isEqualTo("nw");
        assertThat(List.of(settings, nextYear)).extracting(LeaveSettings::year).containsExactly(2027, 2028);
    }
}
