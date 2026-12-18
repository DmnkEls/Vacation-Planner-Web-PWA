package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.event.ActivityReminderDue;
import com.dmnkels.vacationplanner.common.events.EventBus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Erinnerungen an Ausflüge: Am Abend vor einem Ausflug mit Uhrzeit geht eine Erinnerung raus, sofern sie für die
 * Aktivität nicht abgeschaltet ist. Jeder Ausflug wird pro Tag genau einmal angekündigt.
 */
@Service
public class ActivityReminderService {

    private final JdbcClient jdbc;
    private final ActivityService activities;
    private final EventBus events;
    private final Clock clock;

    public ActivityReminderService(JdbcClient jdbc, ActivityService activities, EventBus events, Clock clock) {
        this.jdbc = jdbc;
        this.activities = activities;
        this.events = events;
        this.clock = clock;
    }

    /** Aktivitäten, für die keine Erinnerung gewünscht ist. */
    @Transactional(readOnly = true)
    public Set<UUID> mutedIds(UUID tripId) {
        return Set.copyOf(jdbc.sql("SELECT activity_id FROM activities.reminder_muted WHERE trip_id = :t")
                .param("t", tripId)
                .query((rs, n) -> rs.getObject("activity_id", UUID.class))
                .list());
    }

    /** Nur Aktivitäten dieser Reise lassen sich umstellen; eine fremde Id wirkt wie „nicht gefunden“. */
    @Transactional
    public void setMuted(UUID tripId, UUID activityId, boolean muted) {
        boolean known = activities.list(tripId).stream().anyMatch(a -> a.id().equals(activityId));
        if (!known) {
            throw new ActivityNotFoundException(activityId);
        }
        if (muted) {
            jdbc.sql("""
                            INSERT INTO activities.reminder_muted (activity_id, trip_id)
                            VALUES (:a, :t)
                            ON CONFLICT (activity_id) DO NOTHING
                            """)
                    .param("a", activityId)
                    .param("t", tripId)
                    .update();
        } else {
            jdbc.sql("DELETE FROM activities.reminder_muted WHERE activity_id = :a AND trip_id = :t")
                    .param("a", activityId)
                    .param("t", tripId)
                    .update();
        }
    }

    /**
     * Kündigt alle Ausflüge an, die morgen stattfinden. Rückgabe ist die Anzahl der ausgelösten Erinnerungen.
     * Jeder Ausflug wird über {@code reminder_sent} genau einmal angekündigt, auch bei wiederholten Läufen.
     */
    @Transactional
    public int sendDue(LocalDate today) {
        LocalDate day = today.plusDays(1);
        List<Due> due = jdbc.sql("""
                        SELECT a.id, a.trip_id, a.title, a.start_time, a.place_name
                        FROM activities.activity a
                        WHERE a.activity_date = :day
                          AND a.category = 'EXCURSION'
                          AND a.start_time IS NOT NULL
                          AND NOT EXISTS (SELECT 1 FROM activities.reminder_muted m WHERE m.activity_id = a.id)
                        """)
                .param("day", day)
                .query((rs, n) -> new Due(
                        rs.getObject("id", UUID.class),
                        rs.getObject("trip_id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("start_time", LocalTime.class),
                        rs.getString("place_name")))
                .list();

        int sent = 0;
        Instant now = Instant.now(clock);
        for (Due d : due) {
            int claimed = jdbc.sql("""
                            INSERT INTO activities.reminder_sent (activity_id, activity_date, trip_id, sent_at)
                            VALUES (:a, :d, :t, :at)
                            ON CONFLICT (activity_id, activity_date) DO NOTHING
                            """)
                    .param("a", d.id())
                    .param("d", day)
                    .param("t", d.tripId())
                    .param("at", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                    .update();
            if (claimed == 0) {
                continue; // schon angekündigt
            }
            events.publish(new ActivityReminderDue(null, d.tripId(), d.id(), d.title(), day, d.startTime(),
                    d.placeName(), now));
            sent++;
        }
        return sent;
    }

    @Transactional
    public void deleteByTrip(UUID tripId) {
        jdbc.sql("DELETE FROM activities.reminder_muted WHERE trip_id = :t").param("t", tripId).update();
        jdbc.sql("DELETE FROM activities.reminder_sent WHERE trip_id = :t").param("t", tripId).update();
    }

    private record Due(UUID id, UUID tripId, String title, LocalTime startTime, String placeName) {
    }
}
