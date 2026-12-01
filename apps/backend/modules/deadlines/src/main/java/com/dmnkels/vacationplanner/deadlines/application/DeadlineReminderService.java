package com.dmnkels.vacationplanner.deadlines.application;

import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.deadlines.domain.Deadline;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineStatus;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineRef;
import com.dmnkels.vacationplanner.deadlines.domain.ReminderSettings;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineStateRepository;
import com.dmnkels.vacationplanner.deadlines.domain.event.DeadlineReminderDue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Erinnerungslauf (#22): über alle Reisen, für jede offene Frist, deren Abstand heute einem eingestellten Abstand
 * entspricht. Jede Erinnerung wird genau einmal ausgelöst – die Buchhaltung dafür läuft in derselben Transaktion
 * wie das Event (Transactional Outbox), ein Abbruch lässt nichts Halbes zurück.
 */
@Service
public class DeadlineReminderService {

    private final DeadlineService deadlines;
    private final TripFacts trips;
    private final DeadlineStateRepository state;
    private final EventBus events;
    private final Clock clock;

    public DeadlineReminderService(DeadlineService deadlines, TripFacts trips, DeadlineStateRepository state,
                                   EventBus events, Clock clock) {
        this.deadlines = deadlines;
        this.trips = trips;
        this.state = state;
        this.events = events;
        this.clock = clock;
    }

    /** Löst alle heute fälligen Erinnerungen aus; Rückgabe ist die Anzahl. Aufrufer: der tägliche Scheduler. */
    @Transactional
    public int sendDue(LocalDate today) {
        int sent = 0;
        for (UUID tripId : trips.allTripIds()) {
            TripFact fact = trips.factOf(tripId).orElse(null);
            if (fact == null || (fact.endDate() != null && fact.endDate().isBefore(today))) {
                continue; // gelöscht oder schon vorbei
            }
            List<Integer> offsets = state.settingsOf(tripId).orElse(ReminderSettings.DEFAULT).daysBefore();
            for (Deadline deadline : deadlines.listFor(tripId).deadlines()) {
                if (deadline.status() != DeadlineStatus.OPEN) {
                    continue;
                }
                int days = (int) DeadlineService.daysUntil(today, deadline.dueOn());
                if (!offsets.contains(days)) {
                    continue;
                }
                DeadlineRef ref = new DeadlineRef(deadline.kind(), deadline.referenceId());
                if (state.reminderSent(tripId, ref, deadline.dueOn(), days)) {
                    continue;
                }
                state.markReminderSent(tripId, ref, deadline.dueOn(), days);
                events.publish(new DeadlineReminderDue(null, tripId, deadline.kind(), deadline.referenceId(),
                        deadline.title(), deadline.dueOn(), days, deadline.amountInTripCurrency(),
                        fact.currency(), Instant.now(clock)));
                sent++;
            }
        }
        return sent;
    }
}
