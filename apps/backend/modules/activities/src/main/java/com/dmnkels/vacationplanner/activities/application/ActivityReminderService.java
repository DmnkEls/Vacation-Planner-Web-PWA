package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.event.ActivityReminderDue;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Erinnerungen an Ausflüge und Touren mit Uhrzeit, jede Person für sich: Eine Erinnerung geht zu der Uhrzeit raus,
 * die die Person eingestellt hat, und zwar so viele Tage vor dem Ausflug, wie sie gewählt hat. Jede Person bekommt
 * eine Erinnerung je Ausflug und Tag genau einmal.
 */
@Service
public class ActivityReminderService {

    /** Größter möglicher Vorlauf; so weit im Voraus werden Ausflüge überhaupt betrachtet. */
    static final int MAX_LEAD_DAYS = 2;

    private final JdbcClient jdbc;
    private final TripAccess access;
    private final ReminderSettingsService settings;
    private final EventBus events;

    public ActivityReminderService(JdbcClient jdbc, TripAccess access, ReminderSettingsService settings, EventBus events) {
        this.jdbc = jdbc;
        this.access = access;
        this.settings = settings;
        this.events = events;
    }

    /**
     * Prüft alle Ausflüge der nächsten Tage und kündigt jede Erinnerung an, die jetzt fällig ist: Der Tag ist der
     * Vorlauf vor dem Ausflug, und die Stunde stimmt mit der eingestellten Uhrzeit überein. {@code now} liegt in der
     * Zeitzone der App. Rückgabe ist die Anzahl der ausgelösten Erinnerungen.
     */
    @Transactional
    public int sendDue(ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        List<Excursion> excursions = jdbc.sql("""
                        SELECT a.id, a.trip_id, a.title, a.start_time, a.place_name, a.activity_date
                        FROM activities.activity a
                        WHERE a.category = 'EXCURSION'
                          AND a.start_time IS NOT NULL
                          AND a.activity_date BETWEEN :from AND :to
                        """)
                .param("from", today)
                .param("to", today.plusDays(MAX_LEAD_DAYS))
                .query((rs, n) -> new Excursion(
                        rs.getObject("id", UUID.class),
                        rs.getObject("trip_id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("start_time", LocalTime.class),
                        rs.getString("place_name"),
                        rs.getObject("activity_date", LocalDate.class)))
                .list();

        Map<UUID, ReminderPrefs> prefs = new HashMap<>();
        int sent = 0;
        Instant at = now.toInstant();
        for (Excursion e : excursions) {
            for (UUID user : access.participantIdsOf(e.tripId())) {
                ReminderPrefs p = prefs.computeIfAbsent(user, settings::get);
                if (!p.enabled()) {
                    continue;
                }
                if (!isDue(e.date(), today, now.toLocalTime(), p)) {
                    continue;
                }
                if (claim(e, user, at) == 0) {
                    continue; // schon angekündigt
                }
                events.publish(new ActivityReminderDue(null, e.tripId(), e.id(), e.title(), e.date(), e.startTime(),
                        e.placeName(), p.daysBefore(), user, at));
                sent++;
            }
        }
        return sent;
    }

    /**
     * Ist die Erinnerung dieser Person jetzt fällig? Ja, wenn heute genau der eingestellte Vorlauf vor dem Ausflug ist
     * und die Stunde der eingestellten Uhrzeit entspricht.
     */
    static boolean isDue(LocalDate excursionDate, LocalDate today, LocalTime now, ReminderPrefs prefs) {
        return prefs.enabled()
                && excursionDate.minusDays(prefs.daysBefore()).equals(today)
                && now.getHour() == prefs.remindAt().getHour();
    }

    private int claim(Excursion e, UUID user, Instant at) {
        return jdbc.sql("""
                        INSERT INTO activities.reminder_delivery (activity_id, activity_date, user_id, trip_id, sent_at)
                        VALUES (:a, :d, :u, :t, :at)
                        ON CONFLICT (activity_id, activity_date, user_id) DO NOTHING
                        """)
                .param("a", e.id())
                .param("d", e.date())
                .param("u", user)
                .param("t", e.tripId())
                .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
                .update();
    }

    @Transactional
    public void deleteByTrip(UUID tripId) {
        jdbc.sql("DELETE FROM activities.reminder_delivery WHERE trip_id = :t").param("t", tripId).update();
    }

    private record Excursion(UUID id, UUID tripId, String title, LocalTime startTime, String placeName, LocalDate date) {
    }
}
