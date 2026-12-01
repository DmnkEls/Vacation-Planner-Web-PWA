package com.dmnkels.vacationplanner.activities.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActivityTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2027, 3, 5);

    private static Activity activity(String title, LocalDate date, BigDecimal lat, BigDecimal lng, LocalTime time) {
        return new Activity(UUID.randomUUID(), TRIP, date, time, title, null, null, lat, lng, null, null, null, null,
                0, Instant.EPOCH);
    }

    @Test
    void pflichtfelderWerdenGeprüft() {
        assertThatThrownBy(() -> activity("Fjordkurs", null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Datum");
        assertThatThrownBy(() -> activity("   ", DAY, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Titel");
        assertThatThrownBy(() -> activity("Fjordkurs", DAY, new BigDecimal("95"), null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Breitengrad");
        assertThatThrownBy(() -> activity("Fjordkurs", DAY, null, new BigDecimal("200"), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Längengrad");
        assertThatThrownBy(() -> new Activity(UUID.randomUUID(), TRIP, DAY, null, "Fjordkurs", null, null, null, null,
                null, null, null, null, -1, Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("negativ");
    }

    @Test
    void vorgabenKategorieSonstigesStatusOffen() {
        Activity a = activity("  Fjordkurs  ", DAY, new BigDecimal("60.39"), new BigDecimal("5.32"), null);
        assertThat(a.title()).isEqualTo("Fjordkurs");
        assertThat(a.category()).isEqualTo(ActivityCategory.OTHER);
        assertThat(a.bookingStatus()).isEqualTo(BookingStatus.OPEN);
        assertThat(a.hasTime()).isFalse();
        assertThat(a.latitude()).isEqualByComparingTo("60.39");
    }

    @Test
    void mitUhrzeitIstKeineIdeeMehr() {
        assertThat(activity("Fjordkurs", DAY, null, null, LocalTime.of(10, 30)).hasTime()).isTrue();
    }

    @Test
    void positionÄndernLässtAllesAndereStehen() {
        Activity a = activity("Fjordkurs", DAY, null, null, LocalTime.of(10, 30));
        Activity moved = a.atPosition(3);
        assertThat(moved.position()).isEqualTo(3);
        assertThat(moved.id()).isEqualTo(a.id());
        assertThat(moved.tripId()).isEqualTo(TRIP);
        assertThat(moved.title()).isEqualTo("Fjordkurs");
        assertThat(moved.startTime()).isEqualTo(LocalTime.of(10, 30));
        assertThat(moved.createdAt()).isEqualTo(Instant.EPOCH);
    }
}
