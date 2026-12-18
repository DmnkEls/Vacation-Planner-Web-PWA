package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ActivityReminderHandlerTest {

    private final NotificationService service = mock(NotificationService.class);
    private final PushDispatcher push = mock(PushDispatcher.class);
    private final ActivityReminderHandler handler = new ActivityReminderHandler(service, push);

    ActivityReminderHandlerTest() {
        // store() gibt den gespeicherten Eintrag zurück; ohne diese Zeile wäre der Push-Aufruf null
        when(service.store(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void machtAusDemEventEineErinnerungFürMorgenMitUhrzeitUndOrt() {
        UUID trip = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        handler.handle(new EventEnvelope(event, "ActivityReminderDue", trip, Instant.parse("2027-03-01T19:00:00Z"), """
                {"eventId":"%s","tripId":"%s","activityId":"%s","title":"Delphinbeobachtung",
                 "date":"2027-03-02","startTime":"08:00:00","placeName":"Hafen Puerto",
                 "occurredAt":"2027-03-01T19:00:00Z","unbekannt":"wird ignoriert"}
                """.formatted(event, trip, UUID.randomUUID())));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(service).store(captor.capture());
        Notification n = captor.getValue();
        assertThat(n.eventId()).isEqualTo(event);
        assertThat(n.tripId()).isEqualTo(trip);
        assertThat(n.type()).isEqualTo("ACTIVITY_REMINDER");
        assertThat(n.title()).isEqualTo("Morgen: Delphinbeobachtung");
        assertThat(n.body()).isEqualTo("Um 08:00 Uhr · Hafen Puerto");
        assertThat(n.dueOn()).isEqualTo(LocalDate.of(2027, 3, 2));
        assertThat(n.amount()).isNull();
        verify(push).deliver(n);
    }

    @Test
    void ohneOrtOderUhrzeitBleibtDerTextKurz() {
        UUID trip = UUID.randomUUID();
        handler.handle(new EventEnvelope(UUID.randomUUID(), "ActivityReminderDue", trip, Instant.EPOCH, """
                {"eventId":"%s","tripId":"%s","activityId":"%s","title":"Wanderung","date":"2027-03-02"}
                """.formatted(UUID.randomUUID(), trip, UUID.randomUUID())));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(service).store(captor.capture());
        assertThat(captor.getValue().body()).isEmpty();
        assertThat(captor.getValue().title()).isEqualTo("Morgen: Wanderung");
    }

    @Test
    void unlesbarePayloadsWerdenGeloggtNichtGeworfen() {
        handler.handle(new EventEnvelope(UUID.randomUUID(), "ActivityReminderDue", UUID.randomUUID(), Instant.EPOCH, "{kein json"));

        verify(service, never()).store(any());
        verify(push, never()).deliver(any());
    }
}
