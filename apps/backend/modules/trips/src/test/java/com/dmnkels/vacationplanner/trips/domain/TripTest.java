package com.dmnkels.vacationplanner.trips.domain;

import com.dmnkels.vacationplanner.trips.domain.event.TripStatusChanged;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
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

    // --- mögliche Zeiträume (#17) ---

    @Test
    void ideaCollectsPeriodOptionsWithAtMostOnePreferred() {
        Trip idea = Trip.create(UUID.randomUUID(), "Portugal", null, null, null, "EUR", organizer);
        LocalDate a = START, aEnd = END;
        LocalDate b = START.plusMonths(1), bEnd = END.plusMonths(1);
        LocalDate c = START.plusMonths(2), cEnd = END.plusMonths(2);

        PeriodOption first = idea.addPeriodOption(UUID.randomUUID(), a, aEnd, true);
        idea.addPeriodOption(UUID.randomUUID(), b, bEnd, false);

        // Bevorzugter Zeitraum = Zeitraum der Idee
        assertThat(first.preferred()).isTrue();
        assertThat(idea.getStartDate()).isEqualTo(a);
        assertThat(idea.getEndDate()).isEqualTo(aEnd);
        assertThat(idea.getPeriodOptions()).hasSize(2);

        // Ein anderer wird bevorzugt: höchstens einer trägt die Markierung, der Zeitraum folgt
        UUID secondId = idea.getPeriodOptions().get(1).id();
        idea.setPeriodOptionPreferred(secondId, true);

        assertThat(idea.getPeriodOptions()).filteredOn(PeriodOption::preferred).hasSize(1);
        assertThat(idea.getStartDate()).isEqualTo(b);
        assertThat(idea.getEndDate()).isEqualTo(bEnd);

        // Der bevorzugte Zeitraum fällt weg: die Idee hat dann keinen Zeitraum mehr, die Alternative bleibt
        idea.removePeriodOption(secondId);
        idea.addPeriodOption(UUID.randomUUID(), c, cEnd, false);

        assertThat(idea.getPeriodOptions()).hasSize(2).filteredOn(PeriodOption::preferred).isEmpty();
        assertThat(idea.getStartDate()).isNull();
        assertThat(idea.getEndDate()).isNull();
    }

    @Test
    void periodOptionsRejectDuplicatesInvalidRangesAndTooMany() {
        Trip idea = Trip.create(UUID.randomUUID(), "Portugal", null, null, null, "EUR", organizer);
        idea.addPeriodOption(UUID.randomUUID(), START, END, true);

        assertThatThrownBy(() -> idea.addPeriodOption(UUID.randomUUID(), START, END, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("schon als Möglichkeit");
        assertThatThrownBy(() -> idea.addPeriodOption(UUID.randomUUID(), END, START, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Enddatum");
        assertThatThrownBy(() -> idea.setPeriodOptionPreferred(UUID.randomUUID(), true))
                .isInstanceOf(java.util.NoSuchElementException.class);

        for (int i = 1; i < Trip.MAX_PERIOD_OPTIONS; i++) {
            idea.addPeriodOption(UUID.randomUUID(), START.plusWeeks(i), END.plusWeeks(i), false);
        }
        // Ist die Liste voll, weicht die älteste nicht bevorzugte Alternative statt abzulehnen
        idea.addPeriodOption(UUID.randomUUID(), START.plusWeeks(40), END.plusWeeks(40), false);
        assertThat(idea.getPeriodOptions()).hasSize(Trip.MAX_PERIOD_OPTIONS);
        assertThat(idea.getPeriodOptions().get(0).startDate()).isEqualTo(START); // der bevorzugte bleibt
    }

    @Test
    void updatingAnIdeaKeepsItsPeriodAndPreferredOptionInSync() {
        Trip idea = Trip.create(UUID.randomUUID(), "Portugal", null, null, null, "EUR", organizer);
        LocalDate a = START, aEnd = END;
        LocalDate b = START.plusWeeks(4), bEnd = END.plusWeeks(4);
        idea.addPeriodOption(UUID.randomUUID(), a, aEnd, false);
        idea.addPeriodOption(UUID.randomUUID(), b, bEnd, false);

        // Passt eine Möglichkeit, wird sie bevorzugt
        idea.update("Portugal", null, b, bEnd);
        assertThat(idea.findPeriodOption(idea.getPeriodOptions().get(1).id()).orElseThrow().preferred()).isTrue();

        // Neuer Zeitraum ohne passende Möglichkeit: der bevorzugte Zeitraum bekommt die neuen Daten
        LocalDate c = START.plusWeeks(8), cEnd = END.plusWeeks(8);
        idea.update("Portugal", null, c, cEnd);
        assertThat(idea.getPeriodOptions()).filteredOn(PeriodOption::preferred).singleElement()
                .extracting(PeriodOption::startDate, PeriodOption::endDate)
                .containsExactly(c, cEnd);
        assertThat(idea.getPeriodOptions()).hasSize(2);

        // Ohne Zeitraum gibt es keinen bevorzugten mehr, die Möglichkeiten bleiben
        idea.update("Portugal", null, null, null);
        assertThat(idea.getPeriodOptions()).hasSize(2).filteredOn(PeriodOption::preferred).isEmpty();
    }

    @Test
    void periodOptionsOnlyExistForIdeasAndReservedTrips() {
        Trip trip = tripWithPeriod();
        UUID option = trip.addPeriodOption(UUID.randomUUID(), START.plusWeeks(2), END.plusWeeks(2), false).id();

        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        assertThat(trip.getPeriodOptions()).hasSize(2);        // Anlage-Zeitraum + Alternative bleiben beim Reservieren
        assertThat(trip.getStartDate()).isEqualTo(START);      // der reservierte Zeitraum zählt

        trip.moveTo(TripStatus.PLANNED, WITH_PERIOD);
        assertThat(trip.getPeriodOptions()).isEmpty();         // fest gelegt: Möglichkeiten entfallen
        assertThatThrownBy(() -> trip.addPeriodOption(UUID.randomUUID(), START, END, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Ideen und reservierten");
        assertThatThrownBy(() -> trip.removePeriodOption(option))
                .isInstanceOf(IllegalStateException.class);
        // Optionen aus früheren Ständen werden beim Rehydrieren ignoriert
        trip.attachPeriodOptions(List.of(new PeriodOption(option, START, END, true)));
        assertThat(trip.getPeriodOptions()).isEmpty();
    }

    @Test
    void movingTheReservationToAnotherPeriodIsPossibleAtAnyTime() {
        Trip trip = tripWithPeriod();
        LocalDate alt = START.plusWeeks(3), altEnd = END.plusWeeks(3);
        UUID first = trip.getPeriodOptions().get(0).id();
        UUID altId = trip.addPeriodOption(UUID.randomUUID(), alt, altEnd, false).id();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);

        // anderen Zeitraum reservieren: die Reservierung wandert mit, der bisherige bleibt als Alternative
        trip.setPeriodOptionPreferred(altId, true);
        assertThat(trip.getStartDate()).isEqualTo(alt);
        assertThat(trip.getEndDate()).isEqualTo(altEnd);
        assertThat(trip.getPeriodOptions()).hasSize(2);

        // eine reservierte Reise verliert ihren Zeitraum nicht
        assertThatThrownBy(() -> trip.setPeriodOptionPreferred(altId, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("bevorzugten Zeitraum");
        assertThatThrownBy(() -> trip.removePeriodOption(altId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nicht entfernen");
        assertThat(trip.getStartDate()).isEqualTo(alt);
        trip.removePeriodOption(first);                    // Alternativen dürfen weg
        assertThat(trip.getPeriodOptions()).hasSize(1);

        // aufheben: zurück zur Idee ohne Datenverlust – und jederzeit erneut reservieren
        trip.moveTo(TripStatus.IDEA, NONE);
        assertThat(trip.getStartDate()).isEqualTo(alt);
        assertThat(trip.getPeriodOptions()).hasSize(1);
        assertThat(trip.getPeriodOptions().get(0).preferred()).isTrue();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        assertThat(trip.getStatus()).isEqualTo(TripStatus.RESERVED);
        assertThat(trip.getStartDate()).isEqualTo(alt);
    }

    @Test
    void editingThePeriodOfAReservedTripKeepsThePreferredOptionInSync() {
        Trip trip = tripWithPeriod();
        UUID optionId = trip.getPeriodOptions().get(0).id();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);

        trip.update("Spanien", "Barcelona", START.plusWeeks(2), END.plusWeeks(2));

        assertThat(trip.getPeriodOptions()).hasSize(1);
        assertThat(trip.getPeriodOptions().get(0).id()).isEqualTo(optionId);
        assertThat(trip.getPeriodOptions().get(0).startDate()).isEqualTo(START.plusWeeks(2));
        assertThat(trip.getStartDate()).isEqualTo(START.plusWeeks(2));
    }

    @Test
    void reservedTripsWithoutAPreferredOptionGetTheMatchingOneOnLoading() {
        Trip trip = tripWithPeriod();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        UUID matching = UUID.randomUUID(), other = UUID.randomUUID();

        // Altdaten: passender Zeitraum gespeichert, aber nicht bevorzugt
        trip.attachPeriodOptions(List.of(new PeriodOption(matching, START, END, false)));
        assertThat(trip.getPeriodOptions()).filteredOn(PeriodOption::preferred).singleElement()
                .extracting(PeriodOption::id).isEqualTo(matching);
        assertThat(trip.getStartDate()).isEqualTo(START);

        // weicht der bevorzugte vom Zeitraum der Reise ab, folgt die Reise ihm
        trip.attachPeriodOptions(List.of(new PeriodOption(other, START.plusWeeks(4), END.plusWeeks(4), true)));
        assertThat(trip.getStartDate()).isEqualTo(START.plusWeeks(4));
        assertThat(trip.getEndDate()).isEqualTo(END.plusWeeks(4));
        assertThat(trip.getPeriodOptions()).hasSize(1);
    }

    @Test
    void returningFromPlannedToReservedMakesThePeriodPreferredAgain() {
        Trip trip = tripWithPeriod();
        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);
        trip.moveTo(TripStatus.PLANNED, WITH_PERIOD);
        assertThat(trip.getPeriodOptions()).isEmpty();

        trip.moveTo(TripStatus.RESERVED, WITH_PERIOD);

        assertThat(trip.getPeriodOptions()).singleElement().satisfies(option -> {
            assertThat(option.preferred()).isTrue();
            assertThat(option.startDate()).isEqualTo(START);
            assertThat(option.endDate()).isEqualTo(END);
        });
        assertThat(trip.getStartDate()).isEqualTo(START);
        assertThat(trip.getEndDate()).isEqualTo(END);
    }
}
