package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class TripDeletedHandlerTest {

    private final ItineraryService service = mock(ItineraryService.class);
    private final TripDeletedHandler handler = new TripDeletedHandler(service);

    @Test
    void aDeletedTripRemovesItsRoutes() {
        UUID tripId = UUID.randomUUID();
        EventEnvelope event = new EventEnvelope(UUID.randomUUID(), "TripDeleted", tripId, Instant.now(), "{}");

        handler.handle(event);

        verify(service).deleteByTrip(tripId);
        verifyNoMoreInteractions(service);
    }

    @Test
    void theHandlerHasItsOwnConsumerPerModule() {
        assertThat(handler.consumerName()).isEqualTo("itinerary.trip-deleted");
        assertThat(handler.eventType()).isEqualTo("TripDeleted");
    }
}
