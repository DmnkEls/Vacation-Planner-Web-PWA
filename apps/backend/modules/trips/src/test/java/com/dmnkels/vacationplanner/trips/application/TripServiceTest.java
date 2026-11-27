package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.trips.domain.TripBookingItems;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
    EventBus events;
    @Mock
    TripAccess access;

    private TripService service(TripBookingItems items) {
        return new TripService(trips, events, access, List.of(items));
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
}
