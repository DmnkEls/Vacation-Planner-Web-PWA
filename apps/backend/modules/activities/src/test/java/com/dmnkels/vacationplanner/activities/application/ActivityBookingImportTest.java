package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ActivityBookingImportTest {

    @Test
    void tourenUndFuehrungenBekommenDieKategorieTour() {
        assertThat(ActivityBookingImport.categoryOf("GetYourGuide: Altstadt-Tour")).isEqualTo(ActivityCategory.TOUR);
        assertThat(ActivityBookingImport.categoryOf("Führung im Dom")).isEqualTo(ActivityCategory.TOUR);
    }

    @Test
    void allesAndereBleibtSonstiges() {
        assertThat(ActivityBookingImport.categoryOf("Eintritt Museum")).isEqualTo(ActivityCategory.OTHER);
        assertThat(ActivityBookingImport.categoryOf(null)).isEqualTo(ActivityCategory.OTHER);
    }
}
