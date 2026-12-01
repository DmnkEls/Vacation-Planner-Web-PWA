package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DeadlineReminderHandlerTest {

    private final NotificationService service = mock(NotificationService.class);
    private final PushDispatcher push = mock(PushDispatcher.class);
    private final DeadlineReminderHandler handler = new DeadlineReminderHandler(service, push);

    @Test
    void machtAusDemEventEinenFertigFormuliertenEintrag() {
        UUID trip = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        handler.handle(new EventEnvelope(event, "DeadlineReminderDue", trip, Instant.parse("2027-03-01T05:00:00Z"), """
                {"eventId":"%s","tripId":"%s","kind":"BUDGET_PAYMENT","referenceId":"%s","title":"Hotel Colombo",
                 "dueOn":"2027-03-08","daysBefore":7,"amountInTripCurrency":1200.00,"currency":"EUR",
                 "occurredAt":"2027-03-01T05:00:00Z","unbekannt":"wird ignoriert"}
                """.formatted(event, trip, UUID.randomUUID())));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(service).store(captor.capture());
        Notification n = captor.getValue();
        assertThat(n.eventId()).isEqualTo(event);
        assertThat(n.tripId()).isEqualTo(trip);
        assertThat(n.type()).isEqualTo("DEADLINE_REMINDER");
        assertThat(n.title()).isEqualTo("In 7 Tagen: Hotel Colombo");
        assertThat(n.body()).isEqualTo("Zahlung „Hotel Colombo“ am 08.03.2027 – 1.200,00 EUR");
        assertThat(n.dueOn()).isEqualTo(LocalDate.of(2027, 3, 8));
        assertThat(n.amount()).isEqualByComparingTo("1200.00");
        assertThat(n.currency()).isEqualTo("EUR");
        assertThat(n.createdAt()).isEqualTo(Instant.parse("2027-03-01T05:00:00Z"));
    }

    @Test
    void morgenUndTermineOhneGeldKriegenIhrenEigenenText() {
        UUID trip = UUID.randomUUID();
        handler.handle(new EventEnvelope(UUID.randomUUID(), "DeadlineReminderDue", trip, Instant.EPOCH, """
                {"eventId":"%s","tripId":"%s","kind":"ROUTE_BOARDING","referenceId":"%s","title":"Flug HAM → FCO",
                 "dueOn":"2027-03-02","daysBefore":1,"occurredAt":"2027-03-01T05:00:00Z"}
                """.formatted(UUID.randomUUID(), trip, UUID.randomUUID())));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(service).store(captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("Morgen fällig: Flug HAM → FCO");
        assertThat(captor.getValue().body()).isEqualTo("Boarding „Flug HAM → FCO“ am 02.03.2027");
        assertThat(captor.getValue().amount()).isNull();
    }

    @Test
    void unlesbarePayloadsWerdenGeloggtnichtGeworfen() {
        handler.handle(new EventEnvelope(UUID.randomUUID(), "DeadlineReminderDue", UUID.randomUUID(), Instant.EPOCH, "{kein json"));

        verify(service, org.mockito.Mockito.never()).store(org.mockito.ArgumentMatchers.any());
        assertThat(DeadlineReminderHandler.label(null)).isEqualTo("Frist");
        assertThat(DeadlineReminderHandler.label("ACCOMMODATION_CANCELLATION")).isEqualTo("Kostenlose Stornierung");
        assertThat(new BigDecimal("1").compareTo(BigDecimal.ONE)).isZero();
    }
}
