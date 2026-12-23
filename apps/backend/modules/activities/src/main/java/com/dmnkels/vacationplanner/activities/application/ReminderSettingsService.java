package com.dmnkels.vacationplanner.activities.application;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;

/** Erinnerungseinstellungen je Person lesen und speichern. */
@Service
public class ReminderSettingsService {

    private final JdbcClient jdbc;

    public ReminderSettingsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public ReminderPrefs get(UUID userId) {
        return find(userId).orElse(ReminderPrefs.DEFAULT);
    }

    @Transactional(readOnly = true)
    public Optional<ReminderPrefs> find(UUID userId) {
        return jdbc.sql("SELECT enabled, days_before, remind_at FROM activities.reminder_prefs WHERE user_id = :u")
                .param("u", userId)
                .query((rs, n) -> new ReminderPrefs(rs.getBoolean("enabled"), rs.getInt("days_before"),
                        rs.getObject("remind_at", LocalTime.class)))
                .optional();
    }

    @Transactional
    public ReminderPrefs save(UUID userId, boolean enabled, int daysBefore, LocalTime remindAt) {
        if (daysBefore < 0 || daysBefore > 2) {
            throw new IllegalArgumentException("Der Vorlauf muss zwischen 0 und 2 Tagen liegen.");
        }
        if (remindAt == null) {
            throw new IllegalArgumentException("Die Uhrzeit fehlt.");
        }
        if (remindAt.getMinute() != 0 || remindAt.getSecond() != 0 || remindAt.getNano() != 0) {
            throw new IllegalArgumentException("Die Erinnerung läuft zur vollen Stunde, zum Beispiel 20:00.");
        }
        jdbc.sql("""
                        INSERT INTO activities.reminder_prefs (user_id, enabled, days_before, remind_at)
                        VALUES (:u, :e, :d, :t)
                        ON CONFLICT (user_id) DO UPDATE
                        SET enabled = EXCLUDED.enabled, days_before = EXCLUDED.days_before, remind_at = EXCLUDED.remind_at
                        """)
                .param("u", userId)
                .param("e", enabled)
                .param("d", daysBefore)
                .param("t", remindAt)
                .update();
        return new ReminderPrefs(enabled, daysBefore, remindAt);
    }
}
