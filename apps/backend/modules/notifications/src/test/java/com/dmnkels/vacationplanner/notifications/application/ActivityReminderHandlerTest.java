package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ActivityReminderHandlerTest {

    private final PushDispatcher push = mock(PushDispatcher.class);
    private final ActivityReminderHandler handler = new ActivityReminderHandler(push);

    @Test
    void schicktDieErinnerungNurAnDieEingestellternPerson() {
        UUID trip = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        UUID activity = UUID.randomUUID();
        handler.handle(new EventEnvelope(event, "ActivityReminderDue", trip, Instant.parse("2027-03-01T19:00:00Z"), """
                {"eventId":"%s","tripId":"%s","activityId":"%s","title":"Delphinbeobachtung",
                 "date":"2027-03-02","startTime":"08:00:00","placeName":"Hafen Puerto","daysBefore":1,
                 "recipientId":"%s","unbekannt":"wird ignoriert"}
                """.formatted(event, trip, activity, recipient)));

        verify(push).sendToUser(eq(recipient), eq("Morgen: Delphinbeobachtung"), eq("Um 08:00 Uhr · Hafen Puerto"),
                eq("/trips/" + trip), eq("activity-reminder-" + activity + "-2027-03-02"));
    }

    @Test
    void vorlaufBestimmtDenTitel() {
        UUID trip = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        handler.handle(new EventEnvelope(UUID.randomUUID(), "ActivityReminderDue", trip, Instant.EPOCH, """
                {"eventId":"%s","tripId":"%s","activityId":"%s","title":"Wanderung","date":"2027-03-02",
                 "daysBefore":0,"recipientId":"%s"}
                """.formatted(UUID.randomUUID(), trip, UUID.randomUUID(), recipient)));
        handler.handle(new EventEnvelope(UUID.randomUUID(), "ActivityReminderDue", trip, Instant.EPOCH, """
                {"eventId":"%s","tripId":"%s","activityId":"%s","title":"Wanderung","date":"2027-03-02",
                 "daysBefore":2,"recipientId":"%s"}
                """.formatted(UUID.randomUUID(), trip, UUID.randomUUID(), recipient)));

        verify(push).sendToUser(eq(recipient), eq("Heute: Wanderung"), anyString(), anyString(), anyString());
        verify(push).sendToUser(eq(recipient), eq("Übermorgen: Wanderung"), anyString(), anyString(), anyString());
    }

    @Test
    void ohneEmpfängerWirdNichtsGesendet() {
        UUID trip = UUID.randomUUID();
        handler.handle(new EventEnvelope(UUID.randomUUID(), "ActivityReminderDue", trip, Instant.EPOCH, """
                {"eventId":"%s","tripId":"%s","activityId":"%s","title":"Wanderung","date":"2027-03-02","daysBefore":1}
                """.formatted(UUID.randomUUID(), trip, UUID.randomUUID())));

        verify(push, never()).sendToUser(org.mockito.ArgumentMatchers.any(), anyString(), anyString(), anyString(), anyString());
    }
}
