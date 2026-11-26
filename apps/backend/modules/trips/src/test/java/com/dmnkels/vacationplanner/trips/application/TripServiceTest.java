package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    @Mock
    TripRepository trips;
    @Mock
    EventBus events;
    @Mock
    TripAccess access;

    @InjectMocks
    TripService service;

    @Test
    void createPersistsAndPublishesEvent() {
        when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));

        UUID organizer = UUID.randomUUID();
        Trip created = service.create(new CreateTripCommand(
                "Italien", "Rom", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 14), "EUR", organizer));

        assertThat(created.getStatus()).isEqualTo(TripStatus.DRAFT);
        verify(trips).save(any(Trip.class));
        // Events wurden gepulled und gepublisht → Puffer danach leer
        assertThat(created.peekEvents()).isEmpty();
        verify(events).publishAll(any());
        // Owner wird synchron in derselben Transaktion angelegt (ADR-0008)
        verify(access).grantOwner(created.getId(), organizer);
    }

    @Test
    void publishLoadsSavesAndPublishes() {
        UUID id = UUID.randomUUID();
        Trip trip = Trip.rehydrate(id, "x", "y", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 7),
                TripStatus.DRAFT, "EUR", UUID.randomUUID(),
                com.dmnkels.vacationplanner.trips.domain.PaymentTerms.empty());
        when(trips.findById(id)).thenReturn(Optional.of(trip));
        when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));

        Trip published = service.publish(id);

        assertThat(published.getStatus()).isEqualTo(TripStatus.PUBLISHED);
        verify(events).publishAll(any());
    }

    @Test
    void findAllForReturnsOnlyTripsOfTheUser() {
        UUID user = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();
        Trip trip = Trip.rehydrate(tripId, "x", "y", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 7),
                TripStatus.DRAFT, "EUR", user,
                com.dmnkels.vacationplanner.trips.domain.PaymentTerms.empty());
        when(access.tripIdsOf(user)).thenReturn(java.util.Set.of(tripId));
        when(trips.findAllById(java.util.Set.of(tripId))).thenReturn(List.of(trip));

        assertThat(service.findAllFor(user)).containsExactly(trip);
    }

    @Test
    void deletePublishesTripDeleted() {
        UUID id = UUID.randomUUID();
        Trip trip = Trip.rehydrate(id, "x", "y", null, null, TripStatus.DRAFT, "EUR", UUID.randomUUID(),
                com.dmnkels.vacationplanner.trips.domain.PaymentTerms.empty());
        when(trips.findById(id)).thenReturn(Optional.of(trip));

        service.delete(id);

        verify(trips).deleteById(id);
        verify(events).publishAll(any());
    }

    @Test
    void updateUnknownThrows() {
        UUID id = UUID.randomUUID();
        when(trips.findById(id)).thenReturn(Optional.empty());

        try {
            service.update(id, new UpdateTripCommand("x", null, null, null, null));
        } catch (TripNotFoundException ex) {
            ArgumentCaptor<UUID> captor = ArgumentCaptor.forClass(UUID.class);
            verify(trips).findById(captor.capture());
            assertThat(captor.getValue()).isEqualTo(id);
            return;
        }
        throw new AssertionError("TripNotFoundException erwartet");
    }
}
