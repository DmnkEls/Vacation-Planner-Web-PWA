package com.dmnkels.vacationplanner.trips.domain;

import com.dmnkels.vacationplanner.trips.domain.event.TripStatusChanged;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TripTest {

    private static final LocalDate START = LocalDate.of(2026, 9, 1);
    private static final LocalDate END = LocalDate.of(2026, 9, 7);
    private static final Trip.StatusRequirements NONE = Trip.StatusRequirements.NONE;
    private static final Trip.StatusRequirements WITH_PERIOD = new Trip.StatusRequirements(true, 0, 0);

    private final UUID organizer = UUID.randomUUID();

    private Trip tripWithPeriod() {
        return Trip.create(UUID.randomUUID(), "Spanien", "Barcelona", START, END, "EUR", organizer);
    }

    /** Idee → reserviert → festgelegt → gebucht. */
    private Trip booked() {
        Trip trip = tripWithPeriod();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        trip.moveTo(TripStatus.PLANNED, WITH_PERIOD);
        trip.moveTo(TripStatus.BOOKED, new Trip.StatusRequirements(true, 1, 0));
        return trip;
    }

    @Test
    void newTripIsIdeaAndRegistersCreatedEvent() {
        Trip trip = tripWithPeriod();

        assertThat(trip.getStatus()).isEqualTo(TripStatus.IDEA);
        assertThat(trip.peekEvents()).hasSize(1);
        assertThat(trip.pullEvents().get(0)).isInstanceOf(
                com.dmnkels.vacationplanner.trips.domain.event.TripCreated.class);
    }

    @Test
    void reservingNeedsAPeriodAndRegistersAStatusEvent() {
        Trip idea = Trip.create(UUID.randomUUID(), "x", "y", null, null, "EUR", organizer);
        assertThatThrownBy(() -> idea.moveTo(TripStatus.RESERVED, NONE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Zeitraum");
        assertThat(idea.getStatus()).isEqualTo(TripStatus.IDEA);

        Trip trip = tripWithPeriod();
        trip.pullEvents();

        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);

        assertThat(trip.getStatus()).isEqualTo(TripStatus.RESERVED);
        assertThat(trip.pullEvents()).singleElement()
                .isInstanceOf(TripStatusChanged.class)
                .extracting(e -> ((TripStatusChanged) e).from(), e -> ((TripStatusChanged) e).to())
                .containsExactly("IDEA", "RESERVED");
    }

    @Test
    void statusChangesFollowTheChainInBothDirections() {
        Trip trip = booked();

        trip.moveTo(TripStatus.ARCHIVED, NONE);
        trip.moveTo(TripStatus.PLANNED, WITH_PERIOD);
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        trip.moveTo(TripStatus.IDEA, NONE);

        assertThat(trip.getStatus()).isEqualTo(TripStatus.IDEA);
    }

    @Test
    void skipsAndRepeatsAreRejected() {
        Trip trip = tripWithPeriod();

        assertThatThrownBy(() -> trip.moveTo(TripStatus.BOOKED, new Trip.StatusRequirements(true, 1, 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nicht erlaubt");
        assertThatThrownBy(() -> trip.moveTo(TripStatus.ARCHIVED, NONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trip.moveTo(null, NONE))
                .isInstanceOf(IllegalArgumentException.class);

        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        assertThatThrownBy(() -> trip.moveTo(TripStatus.RESERVED, WITH_PERIOD))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void bookingNeedsAnAccommodationOrRoute() {
        Trip trip = tripWithPeriod();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        trip.moveTo(TripStatus.PLANNED, WITH_PERIOD);

        assertThatThrownBy(() -> trip.moveTo(TripStatus.BOOKED, WITH_PERIOD))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unterkunft");
        trip.moveTo(TripStatus.BOOKED, new Trip.StatusRequirements(true, 0, 1));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.BOOKED);
    }

    @Test
    void bookedTripStaysEditableButProtectsItsPeriod() {
        Trip trip = booked();

        trip.update("Neuer Titel", "Lissabon", START, END);

        assertThat(trip.getTitle()).isEqualTo("Neuer Titel");
        assertThatThrownBy(() -> trip.update("Neuer Titel", "Lissabon", START, END.plusDays(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("bestätigen");

        // bewusst bestätigt lässt sich der Zeitraum ändern
        trip.update("Neuer Titel", "Lissabon", START, END.plusDays(1), true);

        assertThat(trip.getEndDate()).isEqualTo(END.plusDays(1));
    }

    @Test
    void tripWithReservedPeriodCannotLoseIt() {
        Trip trip = tripWithPeriod();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);

        assertThatThrownBy(() -> trip.update("Spanien", "Barcelona", START, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Zeitraum");
    }

    @Test
    void archivedTripIsReadOnlyUntilReactivated() {
        Trip trip = booked();
        trip.moveTo(TripStatus.ARCHIVED, NONE);

        assertThatThrownBy(() -> trip.update("Später", null, START, END, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("reaktivieren");

        trip.moveTo(TripStatus.PLANNED, WITH_PERIOD);
        trip.update("Wieder offen", "Barcelona", START, END);

        assertThat(trip.getTitle()).isEqualTo("Wieder offen");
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
