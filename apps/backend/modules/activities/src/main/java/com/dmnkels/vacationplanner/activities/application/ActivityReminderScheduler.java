package com.dmnkels.vacationplanner.activities.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Kündigt die Ausflüge von morgen an. Standard: abends um 20:00 Mitteleuropäischer Zeit, außerdem beim Start.
 * Ein Fehlschlag wird geloggt; der nächste Lauf holt nach, was noch nicht raus ist.
 */
@Component
public class ActivityReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ActivityReminderScheduler.class);

    private final ActivityReminderService reminders;
    private final Clock clock;
    private final boolean onStartup;

    public ActivityReminderScheduler(ActivityReminderService reminders, Clock clock,
                                     @Value("${app.activities.reminder-on-startup:true}") boolean onStartup) {
        this.reminders = reminders;
        this.clock = clock;
        this.onStartup = onStartup;
    }

    @Scheduled(cron = "${app.activities.reminder-cron:0 0 20 * * *}", zone = "${app.time-zone:Europe/Berlin}")
    public void daily() {
        run();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (onStartup) {
            run();
        }
    }

    void run() {
        try {
            int sent = reminders.sendDue(LocalDate.now(clock));
            if (sent > 0) {
                log.info("[ACTIVITIES] {} Ausflug-Erinnerung(en) ausgelöst", sent);
            }
        } catch (RuntimeException e) {
            log.warn("[ACTIVITIES] Erinnerungslauf fehlgeschlagen: {}", e.toString());
        }
    }
}
