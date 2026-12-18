package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TripDeletedHandlerTest {

    @Mock
    private ActivityService service;

    @Mock
    private ActivityDoneService done;

    @Mock
    private ActivityReminderService reminders;

    @InjectMocks
    private TripDeletedHandler handler;

    @Test
    void hörtAufTripDeletedUndRäumtDieAktivitätenAuf() {
        UUID trip = UUID.randomUUID();
        assertThat(handler.consumerName()).isEqualTo("activities.trip-deleted");
        assertThat(handler.eventType()).isEqualTo("TripDeleted");
        handler.handle(new EventEnvelope(UUID.randomUUID(), "TripDeleted", trip, Instant.EPOCH, "{}"));
        verify(service).deleteByTrip(trip);
        verify(done).deleteByTrip(trip);
        verify(reminders).deleteByTrip(trip);
    }
}
