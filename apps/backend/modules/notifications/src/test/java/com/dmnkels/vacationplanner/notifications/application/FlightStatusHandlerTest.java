package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class FlightStatusHandlerTest {

    private final NotificationService service = mock(NotificationService.class);
    private final PushDispatcher push = mock(PushDispatcher.class);
    private final FlightStatusHandler handler = new FlightStatusHandler(service, push);

    @Test
    void machtAusDemEventEinenEintragMitPush() {
        UUID trip = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        Notification stored = new Notification(UUID.randomUUID(), event, trip, "FLIGHT_STATUS", "t", "b", null, null, null,
                Instant.EPOCH);
        org.mockito.Mockito.when(service.store(any())).thenReturn(stored);

        handler.handle(new EventEnvelope(event, "FlightStatusChanged", trip, Instant.parse("2026-12-08T09:00:00Z"), """
                {"eventId":null,"tripId":"%s","routeId":"%s","title":"Flug LH 400: 25 Min. später",
                 "body":"Abflug FRA jetzt 11:25 statt 11:00 Uhr.","occurredAt":"2026-12-08T09:00:00Z","unbekannt":1}
                """.formatted(trip, UUID.randomUUID())));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(service).store(captor.capture());
        Notification n = captor.getValue();
        assertThat(n.eventId()).isEqualTo(event);
        assertThat(n.tripId()).isEqualTo(trip);
        assertThat(n.type()).isEqualTo("FLIGHT_STATUS");
        assertThat(n.title()).isEqualTo("Flug LH 400: 25 Min. später");
        assertThat(n.body()).isEqualTo("Abflug FRA jetzt 11:25 statt 11:00 Uhr.");
        assertThat(n.dueOn()).isNull();
        assertThat(n.createdAt()).isEqualTo(Instant.parse("2026-12-08T09:00:00Z"));
        verify(push).deliver(stored);
    }

    @Test
    void unlesbareOderUnvollstaendigeEventsWerdenUebergangen() {
        handler.handle(new EventEnvelope(UUID.randomUUID(), "FlightStatusChanged", UUID.randomUUID(), Instant.EPOCH, "{kein json"));
        handler.handle(new EventEnvelope(UUID.randomUUID(), "FlightStatusChanged", UUID.randomUUID(), Instant.EPOCH,
                "{\"tripId\":\"" + UUID.randomUUID() + "\"}"));

        verify(service, never()).store(any());
    }
}
