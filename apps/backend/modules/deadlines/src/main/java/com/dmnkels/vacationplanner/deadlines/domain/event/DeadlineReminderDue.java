package com.dmnkels.vacationplanner.deadlines.domain.event;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Eine Frist rückt näher (#22): für den eingestellten Abstand wurde noch keine Erinnerung rausgeschickt. Das
 * Modul {@code notifications} macht daraus eine Erinnerung; die Zustellung (Web Push) kommt mit #28.
 *
 * @param daysBefore  Abstand in Tagen, für den erinnert wurde
 * @param currency     Reiserwährung des Betrags (ISO-4217)
 */
public record DeadlineReminderDue(
        UUID eventId,
        UUID tripId,
        String kind,
        UUID referenceId,
        String title,
        LocalDate dueOn,
        int daysBefore,
        BigDecimal amountInTripCurrency,
        String currency,
        Instant occurredAt) implements DomainEvent {

    /** Typname im Event-Envelope ({@code OutboxEventBus} nimmt den Klassennamen). */
    public static final String TYPE = "DeadlineReminderDue";

    @Override
    public UUID aggregateId() {
        return tripId;
    }
}
