package com.dmnkels.vacationplanner.accommodation.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PortCallTest {

    private static final LocalDate START = LocalDate.of(2026, 12, 11);
    private static final BigDecimal LAT = new BigDecimal("32.646");
    private static final BigDecimal LON = new BigDecimal("-16.908");

    private static PortCall port(LocalDate day, String name) {
        return new PortCall(day, name, LAT, LON, LocalTime.of(8, 0), LocalTime.of(17, 0));
    }

    private static StayDetails cruise(List<PortCall> calls) {
        return new StayDetails(START, null, START.plusDays(7), null, null, null, null, null, null, calls);
    }

    @Test
    void seaDayDropsCoordinatesAndTimes() {
        PortCall sea = new PortCall(START, "  ", LAT, LON, LocalTime.of(8, 0), LocalTime.of(17, 0));

        assertThat(sea.isSeaDay()).isTrue();
        assertThat(sea.latitude()).isNull();
        assertThat(sea.arrivalTime()).isNull();
        assertThat(sea.departureTime()).isNull();
    }

    @Test
    void departureMustFollowArrival() {
        assertThatThrownBy(() -> new PortCall(START, "Funchal", LAT, LON, LocalTime.of(17, 0), LocalTime.of(8, 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Abfahrt nach der Ankunft");
    }

    @Test
    void coordinatesBelongTogether() {
        assertThatThrownBy(() -> new PortCall(START, "Funchal", LAT, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void portCallsAreSortedAndMakeACruise() {
        StayDetails stay = cruise(List.of(port(START.plusDays(2), "Funchal"), port(START, "Las Palmas")));

        assertThat(stay.isCruise()).isTrue();
        assertThat(stay.portCalls()).extracting(PortCall::placeName).containsExactly("Las Palmas", "Funchal");
    }

    @Test
    void ordinaryStayHasNoPortCalls() {
        StayDetails stay = new StayDetails(START, null, START.plusDays(2), null, null, null, null, null, null);

        assertThat(stay.isCruise()).isFalse();
        assertThat(stay.portCalls()).isEmpty();
        assertThat(new StayDetails(START, null, START.plusDays(2), null, null, null, null, null, null, null))
                .isEqualTo(stay);
    }

    @Test
    void eachDayOnlyOnce() {
        assertThatThrownBy(() -> cruise(List.of(port(START, "A"), port(START, "B"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("zweimal");
    }

    @Test
    void portCallsLieWithinTheCruise() {
        assertThatThrownBy(() -> cruise(List.of(port(START.minusDays(1), "A"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nicht im Zeitraum");
        // Ausschiffungstag (Check-out) gehört noch dazu
        assertThat(cruise(List.of(port(START.plusDays(7), "Las Palmas"))).portCalls()).hasSize(1);
    }

    @Test
    void portCallsNeedTheCruisePeriod() {
        assertThatThrownBy(() -> new StayDetails(null, null, null, null, null, null, null, null, null,
                List.of(port(START, "A"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Zeitraum der Kreuzfahrt");
    }
}
