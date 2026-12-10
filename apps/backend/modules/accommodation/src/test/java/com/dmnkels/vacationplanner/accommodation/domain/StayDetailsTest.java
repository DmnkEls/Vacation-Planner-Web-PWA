package com.dmnkels.vacationplanner.accommodation.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StayDetailsTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 6, 14);

    @Test
    void checkInAndCheckOutBelongTogether() {
        assertThatThrownBy(() -> stay(MONDAY, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Check-in und Check-out");
        assertThatThrownBy(() -> stay(null, MONDAY.plusDays(3)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Check-in und Check-out");
        assertThatThrownBy(() -> stay(MONDAY, MONDAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nach dem Check-in");
    }

    @Test
    void blankTextIsDroppedAndNoStayMeansNothingIsKnown() {
        StayDetails stay = new StayDetails(null, null, null, null, "  ", "", null, "  ", null);

        assertThat(stay.address()).isNull();
        assertThat(stay.bookingReference()).isNull();
        assertThat(stay.contactEmail()).isNull();
        assertThat(stay.isDated()).isFalse();
        assertThat(stay.nights()).isZero();
        assertThat(stay.checkInAt()).isNull();
        assertThat(StayDetails.NONE).isEqualTo(stay);
    }

    @Test
    void sameDayTurnoverIsNoOverlap() {
        StayDetails first = new StayDetails(MONDAY, LocalTime.of(15, 0), MONDAY.plusDays(3), LocalTime.of(11, 0),
                null, null, null, null, null);
        StayDetails sameDayTurnover = new StayDetails(MONDAY.plusDays(3), LocalTime.of(15, 0), MONDAY.plusDays(6),
                LocalTime.of(11, 0), null, null, null, null, null);
        StayDetails tooEarly = stay(MONDAY.plusDays(2), MONDAY.plusDays(5));
        StayDetails aroundIt = stay(MONDAY.minusDays(2), MONDAY.plusDays(9));

        assertThat(first.overlaps(sameDayTurnover)).isFalse();
        assertThat(sameDayTurnover.overlaps(first)).isFalse();
        assertThat(first.overlaps(tooEarly)).isTrue();
        assertThat(tooEarly.overlaps(first)).isTrue();
        assertThat(first.overlaps(aroundIt)).isTrue();
        assertThat(first.overlaps(StayDetails.NONE)).isFalse();

        // Ohne Uhrzeit gilt der Beginn des Tages: Auschecken am 17. und Einchecken am 17. ist erlaubt,
        // der 16. bis 17. nicht.
        assertThat(stay(MONDAY, MONDAY.plusDays(3)).overlaps(stay(MONDAY.plusDays(3), MONDAY.plusDays(6)))).isFalse();
        assertThat(stay(MONDAY, MONDAY.plusDays(3)).overlaps(stay(MONDAY.plusDays(2), MONDAY.plusDays(3)))).isTrue();
    }

    @Test
    void sameDayTurnoverIgnoresTimes() {
        // Kreuzfahrt bis Montag 16 Uhr, Hotel ab Montag 15 Uhr: keine gemeinsame Nacht, also keine Überschneidung
        StayDetails cruise = new StayDetails(MONDAY.minusDays(7), LocalTime.of(15, 0), MONDAY, LocalTime.of(16, 0),
                null, null, null, null, null);
        StayDetails hotel = new StayDetails(MONDAY, LocalTime.of(15, 0), MONDAY.plusDays(1), LocalTime.of(11, 0),
                null, null, null, null, null);

        assertThat(cruise.overlaps(hotel)).isFalse();
        assertThat(hotel.overlaps(cruise)).isFalse();
    }

    @Test
    void nightsCountTheNightsBeforeTheCheckOutDay() {
        StayDetails stay = stay(MONDAY, MONDAY.plusDays(3));

        assertThat(stay.nights()).isEqualTo(3);
        assertThat(stay.covers(MONDAY)).isTrue();
        assertThat(stay.covers(MONDAY.plusDays(2))).isTrue();
        assertThat(stay.covers(MONDAY.plusDays(3))).as("Tag der Abreise").isFalse();
        assertThat(stay.covers(MONDAY.minusDays(1))).isFalse();
        assertThat(StayDetails.NONE.covers(MONDAY)).isFalse();
    }

    @Test
    void isWithinIncludesBothBorders() {
        StayDetails stay = stay(MONDAY, MONDAY.plusDays(3));

        assertThat(stay.isWithin(MONDAY, MONDAY.plusDays(3))).isTrue();
        assertThat(stay.isWithin(MONDAY.minusDays(1), MONDAY.plusDays(4))).isTrue();
        assertThat(stay.isWithin(MONDAY.plusDays(1), MONDAY.plusDays(3))).isFalse();
        assertThat(stay.isWithin(MONDAY, MONDAY.plusDays(2))).isFalse();
        assertThat(StayDetails.NONE.isWithin(MONDAY, MONDAY.plusDays(3))).isFalse();
    }

    @Test
    void timesAreOptionalAndDefaultToTheStartOfTheDay() {
        assertThat(stay(MONDAY, MONDAY.plusDays(1)).checkInAt()).isEqualTo(MONDAY.atStartOfDay());
        StayDetails timed = new StayDetails(MONDAY, LocalTime.of(15, 30), MONDAY.plusDays(1), LocalTime.of(11, 0),
                "Strandweg 1, Alvor", "AB-4711", "Ana", "+351 123", "ana@example.test");
        assertThat(timed.checkInAt()).isEqualTo(MONDAY.atTime(15, 30));
        assertThat(timed.checkOutAt()).isEqualTo(MONDAY.plusDays(1).atTime(11, 0));
        assertThat(timed.address()).isEqualTo("Strandweg 1, Alvor");
    }

    private static StayDetails stay(LocalDate checkIn, LocalDate checkOut) {
        return new StayDetails(checkIn, null, checkOut, null, null, null, null, null, null);
    }
}
