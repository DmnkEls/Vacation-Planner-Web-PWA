package com.dmnkels.vacationplanner.trips.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TripTest {

    private final UUID organizer = UUID.randomUUID();

    @Test
    void newTripIsDraftAndRegistersCreatedEvent() {
        Trip trip = Trip.create(UUID.randomUUID(), "Italien", "Rom",
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 14), "EUR", organizer);

        assertThat(trip.getStatus()).isEqualTo(TripStatus.DRAFT);
        assertThat(trip.peekEvents()).hasSize(1);
        assertThat(trip.pullEvents().get(0)).isInstanceOf(
                com.dmnkels.vacationplanner.trips.domain.event.TripCreated.class);
    }

    @Test
    void publishSwitchesToPublishedAndRegistersEvent() {
        Trip trip = Trip.create(UUID.randomUUID(), "Spanien", "Barcelona",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 7), "EUR", organizer);
        trip.pullEvents(); // Created verwerfen

        trip.publish();

        assertThat(trip.getStatus()).isEqualTo(TripStatus.PUBLISHED);
        assertThat(trip.pullEvents()).hasSize(1);
    }

    @Test
    void cannotPublishTwice() {
        Trip trip = Trip.create(UUID.randomUUID(), "x", "y",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 7), "EUR", organizer);
        trip.publish();

        assertThatThrownBy(trip::publish).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void updateRejectsEndBeforeStart() {
        Trip trip = Trip.create(UUID.randomUUID(), "x", "y",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 10), "EUR", organizer);

        assertThatThrownBy(() -> trip.update("x", "y",
                LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void createRejectsEndBeforeStart() {
        assertThatThrownBy(() -> Trip.create(UUID.randomUUID(), "x", "y",
                LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 1), "EUR", organizer))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void createRejectsBlankTitleAndBadCurrency() {
        assertThatThrownBy(() -> Trip.create(UUID.randomUUID(), " ", "y", null, null, "EUR", organizer))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Trip.create(UUID.randomUUID(), "x", "y", null, null, "euro", organizer))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void updateRejectsBlankTitle() {
        Trip trip = Trip.create(UUID.randomUUID(), "x", "y", null, null, "EUR", organizer);

        assertThatThrownBy(() -> trip.update(null, "y", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deleteRegistersTripDeletedEvent() {
        Trip trip = Trip.create(UUID.randomUUID(), "x", "y", null, null, "EUR", organizer);
        trip.pullEvents();

        trip.delete();

        assertThat(trip.pullEvents()).singleElement().isInstanceOf(
                com.dmnkels.vacationplanner.trips.domain.event.TripDeleted.class);
    }

    @Test
    void publishedTripCannotBeUpdated() {
        Trip trip = Trip.create(UUID.randomUUID(), "x", "y",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 7), "EUR", organizer);
        trip.publish();

        assertThatThrownBy(() -> trip.update("neu", null, null, null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void locateAcceptsValidCoordinatesAndClearsThemWithNull() {
        Trip trip = Trip.create(UUID.randomUUID(), "x", "Lissabon", null, null, "EUR", UUID.randomUUID());
        trip.locate(38.72, -9.14);
        assertThat(trip.getLatitude()).isEqualTo(38.72);
        trip.locate(null, null);
        assertThat(trip.getLongitude()).isNull();
    }

    @Test
    void locateRejectsHalfOrOutOfRangeCoordinates() {
        Trip trip = Trip.create(UUID.randomUUID(), "x", "y", null, null, "EUR", UUID.randomUUID());
        assertThatThrownBy(() -> trip.locate(10.0, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trip.locate(91.0, 0.0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trip.locate(0.0, 181.0)).isInstanceOf(IllegalArgumentException.class);
    }
}
