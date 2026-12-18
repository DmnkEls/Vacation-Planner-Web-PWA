package com.dmnkels.vacationplanner.activities.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Prüft jede volle Stunde, welche Erinnerungen jetzt fällig sind. Die Uhrzeit einer Person ist ihre eigene
 * Einstellung; der Lauf selbst ist stündlich, damit auch frühe oder späte Uhrzeiten getroffen werden.
 * Ein Fehlschlag wird geloggt; der nächste Lauf holt nach, was noch nicht raus ist.
 */
@Component
public class ActivityReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ActivityReminderScheduler.class);

    private final ActivityReminderService reminders;
    private final Clock clock;
    private final ZoneId zone;
    private final boolean onStartup;

    public ActivityReminderScheduler(ActivityReminderService reminders, Clock clock,
                                     @Value("${app.time-zone:Europe/Berlin}") String zone,
                                     @Value("${app.activities.reminder-on-startup:true}") boolean onStartup) {
        this.reminders = reminders;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
        this.onStartup = onStartup;
    }

    @Scheduled(cron = "${app.activities.reminder-cron:0 0 * * * *}", zone = "${app.time-zone:Europe/Berlin}")
    public void hourly() {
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
            int sent = reminders.sendDue(ZonedDateTime.now(clock).withZoneSameInstant(zone));
            if (sent > 0) {
                log.info("[ACTIVITIES] {} Ausflug-Erinnerung(en) ausgelöst", sent);
            }
        } catch (RuntimeException e) {
            log.warn("[ACTIVITIES] Erinnerungslauf fehlgeschlagen: {}", e.toString());
        }
    }
}
