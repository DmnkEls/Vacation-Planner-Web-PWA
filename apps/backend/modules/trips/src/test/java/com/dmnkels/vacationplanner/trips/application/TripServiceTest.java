package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;
import com.dmnkels.vacationplanner.trips.domain.PeriodOption;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.common.domain.TripBookingItems;
import com.dmnkels.vacationplanner.common.domain.TripStarter;
import com.dmnkels.vacationplanner.trips.domain.TripPeriodOptionRepository;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    /** Fake für die Module, die Unterkünfte und Strecken zählen (#20, #21). */
    private record Booked(long accommodations, long routes) implements TripBookingItems {
        @Override
        public long countAccommodations(UUID tripId) {
            return accommodations;
        }

        @Override
        public long countRoutes(UUID tripId) {
            return routes;
        }
    }

    @Mock
    TripRepository trips;
    @Mock
    TripPeriodOptionRepository periods;
    @Mock
    EventBus events;
    @Mock
    TripAccess access;
    @Mock
    TripStarter starter;

    private TripService service(TripBookingItems items) {
        return new TripService(trips, periods, events, access, List.of(items), List.of(starter));
    }

    private Trip plannedTrip(UUID id) {
        Trip trip = Trip.rehydrate(id, "x", "y", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 7),
                TripStatus.PLANNED, "EUR", UUID.randomUUID(), PaymentTerms.empty());
        when(trips.findById(id)).thenReturn(Optional.of(trip));
        return trip;
    }

    @Test
    void createPersistsAndPublishesEvent() {
        when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));

        UUID organizer = UUID.randomUUID();
        Trip created = service(new Booked(0, 0)).create(new CreateTripCommand(
                "Italien", "Rom", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 14), "EUR", organizer));

        assertThat(created.getStatus()).isEqualTo(TripStatus.IDEA);
        verify(trips).save(any(Trip.class));
        // Events wurden gepulled und gepublisht → Puffer danach leer
        assertThat(created.peekEvents()).isEmpty();
        verify(events).publishAll(any());
        // Owner wird synchron in derselben Transaktion angelegt (ADR-0008)
        verify(access).grantOwner(created.getId(), organizer);
        // Starter befüllen die neue Reise in derselben Transaktion (#50) – nach dem Owner
        var order = inOrder(access, starter);
        order.verify(access).grantOwner(created.getId(), organizer);
        order.verify(starter).onStart(created.getId(), organizer);
    }

    @Test
    void createFailsWhenAStarterFails() {
        when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
        UUID organizer = UUID.randomUUID();
        doThrow(new IllegalArgumentException("Packliste nicht anlegbar")).when(starter).onStart(any(), any());

        // Scheitert ein Starter, gibt es die Reise nicht – aufrufend läuft alles in einer Transaktion zurück.
        assertThatThrownBy(() -> service(new Booked(0, 0)).create(new CreateTripCommand(
                "Italien", "Rom", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 14), "EUR", organizer)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(events, never()).publishAll(any());
    }

    @Test
    void changeStatusSavesTheTripAndPublishesTheEvent() {
        UUID id = UUID.randomUUID();
        plannedTrip(id);
        when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));

        Trip booked = service(new Booked(1, 0)).changeStatus(id, TripStatus.BOOKED);

        assertThat(booked.getStatus()).isEqualTo(TripStatus.BOOKED);
        verify(events).publishAll(any());
    }

    @Test
    void bookingIsRejectedWithoutAccommodationOrRoute() {
        UUID id = UUID.randomUUID();
        plannedTrip(id);

        assertThatThrownBy(() -> service(new Booked(0, 0)).changeStatus(id, TripStatus.BOOKED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unterkunft");
        verify(trips, never()).save(any());
        verify(events, never()).publishAll(any());
    }

    @Test
    void invalidTransitionIsRejected() {
        UUID id = UUID.randomUUID();
        plannedTrip(id);

        assertThatThrownBy(() -> service(new Booked(1, 1)).changeStatus(id, TripStatus.IDEA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nicht erlaubt");
        verify(trips, never()).save(any());
    }

    @Test
    void findAllForReturnsOnlyTripsOfTheUser() {
        UUID user = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();
        Trip trip = Trip.rehydrate(tripId, "x", "y", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 7),
                TripStatus.IDEA, "EUR", user, PaymentTerms.empty());
        when(access.tripIdsOf(user)).thenReturn(java.util.Set.of(tripId));
        when(trips.findAllById(java.util.Set.of(tripId))).thenReturn(List.of(trip));

        assertThat(service(new Booked(0, 0)).findAllFor(user)).containsExactly(trip);
    }

    @Test
    void deletePublishesTripDeleted() {
        UUID id = UUID.randomUUID();
        Trip trip = Trip.rehydrate(id, "x", "y", null, null, TripStatus.IDEA, "EUR", UUID.randomUUID(),
                PaymentTerms.empty());
        when(trips.findById(id)).thenReturn(Optional.of(trip));

        service(new Booked(0, 0)).delete(id);

        verify(trips).deleteById(id);
        verify(events).publishAll(any());
    }

    @Test
    void updateUnknownThrows() {
        UUID id = UUID.randomUUID();
        when(trips.findById(id)).thenReturn(Optional.empty());

        try {
            service(new Booked(0, 0)).update(id, new UpdateTripCommand("x", null, null, null, null));
        } catch (TripNotFoundException ex) {
            ArgumentCaptor<UUID> captor = ArgumentCaptor.forClass(UUID.class);
            verify(trips).findById(captor.capture());
            assertThat(captor.getValue()).isEqualTo(id);
            return;
        }
        throw new AssertionError("TripNotFoundException erwartet");
    }

    // --- mögliche Zeiträume (#17) ---

    /** Nachbildung des Ports: die gespeicherten Optionen wandern bei replaceAll in eine Liste. */
    private List<PeriodOption> stored = new ArrayList<>();

    private Trip ideaWithStoredPeriod(UUID id) {
        Trip idea = Trip.create(id, "Portugal", null, LocalDate.of(2027, 6, 12), LocalDate.of(2027, 6, 18),
                "EUR", UUID.randomUUID());
        stored = new ArrayList<>(idea.getPeriodOptions());
        when(trips.findById(id)).thenReturn(Optional.of(idea));
        when(periods.findByTripId(id)).thenAnswer(inv -> List.copyOf(stored));
        lenient().doAnswer(inv -> {
            stored = new ArrayList<>(inv.getArgument(1));
            return null;
        }).when(periods).replaceAll(eq(id), any());
        lenient().when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
        return idea;
    }

    @Test
    void addPeriodReplacesTheStoredOptionsOfTheIdea() {
        UUID id = UUID.randomUUID();
        Trip idea = ideaWithStoredPeriod(id);
        UUID option = UUID.randomUUID();

        Trip updated = service(new Booked(0, 0)).addPeriod(id, option, LocalDate.of(2027, 7, 3),
                LocalDate.of(2027, 7, 10), false);

        assertThat(updated.getPeriodOptions()).hasSize(2);
        assertThat(updated.getStartDate()).isEqualTo(LocalDate.of(2027, 6, 12));
        assertThat(stored).hasSize(2).extracting(PeriodOption::id).contains(option);
        assertThat(idea.getPeriodOptions()).hasSize(2);
    }

    @Test
    void preferringAnotherPeriodMovesThePeriodOfTheIdea() {
        UUID id = UUID.randomUUID();
        ideaWithStoredPeriod(id);
        UUID option = UUID.randomUUID();
        service(new Booked(0, 0)).addPeriod(id, option, LocalDate.of(2027, 7, 3), LocalDate.of(2027, 7, 10), false);

        Trip updated = service(new Booked(0, 0)).setPeriodPreferred(id, option, true);

        assertThat(updated.getStartDate()).isEqualTo(LocalDate.of(2027, 7, 3));
        assertThat(updated.getPeriodOptions()).filteredOn(PeriodOption::preferred).singleElement()
                .extracting(PeriodOption::id).isEqualTo(option);
        assertThat(stored).filteredOn(PeriodOption::preferred).singleElement()
                .extracting(PeriodOption::id).isEqualTo(option);
    }

    @Test
    void removingThePreferredPeriodClearsThePeriodOfTheIdea() {
        UUID id = UUID.randomUUID();
        Trip idea = ideaWithStoredPeriod(id);
        UUID preferred = idea.getPeriodOptions().get(0).id();

        Trip updated = service(new Booked(0, 0)).removePeriod(id, preferred);

        assertThat(updated.getPeriodOptions()).isEmpty();
        assertThat(updated.getStartDate()).isNull();
        assertThat(stored).isEmpty();
    }

    @Test
    void unknownPeriodOfATripIsNotFound() {
        UUID id = UUID.randomUUID();
        ideaWithStoredPeriod(id);
        UUID unknown = UUID.randomUUID();

        assertThatThrownBy(() -> service(new Booked(0, 0)).removePeriod(id, unknown))
                .isInstanceOf(PeriodOptionNotFoundException.class)
                .extracting(ex -> ((PeriodOptionNotFoundException) ex).optionId()).isEqualTo(unknown);
        verify(periods, never()).replaceAll(any(), any());
    }

    @Test
    void reservingWithAPeriodMakesItTheReservedOne() {
        UUID id = UUID.randomUUID();
        ideaWithStoredPeriod(id);
        UUID option = UUID.randomUUID();
        service(new Booked(0, 0)).addPeriod(id, option, LocalDate.of(2027, 7, 3), LocalDate.of(2027, 7, 10), false);

        Trip reserved = service(new Booked(0, 0)).changeStatus(id, TripStatus.RESERVED, option);

        assertThat(reserved.getStatus()).isEqualTo(TripStatus.RESERVED);
        assertThat(reserved.getStartDate()).isEqualTo(LocalDate.of(2027, 7, 3));
        assertThat(reserved.getPeriodOptions()).hasSize(2);
        assertThat(stored).filteredOn(PeriodOption::preferred).singleElement()
                .extracting(PeriodOption::id).isEqualTo(option);
        // einmal für den hinzugefügten Zeitraum, einmal für die Reservierung
        verify(events, org.mockito.Mockito.times(2)).publishAll(any());
    }

    @Test
    void periodIsOnlyAcceptedFromTheTripAndOnlyWhenReserving() {
        UUID id = UUID.randomUUID();
        Trip idea = ideaWithStoredPeriod(id);
        UUID preferred = idea.getPeriodOptions().get(0).id();
        UUID unknown = UUID.randomUUID();

        assertThatThrownBy(() -> service(new Booked(0, 0)).changeStatus(id, TripStatus.RESERVED, unknown))
                .isInstanceOf(PeriodOptionNotFoundException.class);
        assertThat(idea.getStatus()).isEqualTo(TripStatus.IDEA);

        service(new Booked(0, 0)).changeStatus(id, TripStatus.RESERVED);
        assertThatThrownBy(() -> service(new Booked(0, 0)).changeStatus(id, TripStatus.PLANNED, preferred))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nur beim Reservieren");
        assertThat(idea.getStatus()).isEqualTo(TripStatus.RESERVED);
    }

    @Test
    void plannedTripsDoNotLoadOrStorePeriodOptions() {
        UUID id = UUID.randomUUID();
        plannedTrip(id);
        UUID option = UUID.randomUUID();

        assertThatThrownBy(() -> service(new Booked(0, 0)).addPeriod(id, option, LocalDate.of(2027, 7, 3),
                LocalDate.of(2027, 7, 10), false))
                .isInstanceOf(IllegalStateException.class);
        verify(periods, never()).replaceAll(any(), any());
    }
}
