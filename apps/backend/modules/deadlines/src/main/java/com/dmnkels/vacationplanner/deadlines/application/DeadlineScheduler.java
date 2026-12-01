package com.dmnkels.vacationplanner.deadlines.application;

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
 * Löst den Erinnerungslauf einmal am Tag aus (Standard 08:10 Mitteleuropäischer Zeit) und nach dem Start – so
 * kommt die Erinnerung auch dann, wenn der Server zur Tageszeit nicht lief. Ein Fehlschlag wird geloggt und kostet
 * nichts: morgen ist der nächste Lauf, die Buchhaltung merkt sich, was schon raus ist.
 */
@Component
public class DeadlineScheduler {

    private static final Logger log = LoggerFactory.getLogger(DeadlineScheduler.class);

    private final DeadlineReminderService reminders;
    private final Clock clock;
    private final boolean onStartup;

    public DeadlineScheduler(DeadlineReminderService reminders, Clock clock,
                             @Value("${app.deadlines.reminder-on-startup:true}") boolean onStartup) {
        this.reminders = reminders;
        this.clock = clock;
        this.onStartup = onStartup;
    }

    @Scheduled(cron = "${app.deadlines.reminder-cron:0 10 8 * * *}", zone = "${app.time-zone:Europe/Berlin}")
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
                log.info("[DEADLINES] {} Erinnerung(en) ausgelöst", sent);
            }
        } catch (RuntimeException e) {
            log.warn("[DEADLINES] Erinnerungslauf fehlgeschlagen: {}", e.toString());
        }
    }
}
