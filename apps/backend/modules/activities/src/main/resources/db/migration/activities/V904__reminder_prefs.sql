-- Erinnerungen pro Person: Schalter, Vorlauf in Tagen und Uhrzeit. Die Ausnahmen je Aktivität entfallen.
DROP TABLE IF EXISTS activities.reminder_muted;

CREATE TABLE IF NOT EXISTS activities.reminder_prefs (
    user_id     UUID     PRIMARY KEY,
    enabled     BOOLEAN  NOT NULL DEFAULT TRUE,
    days_before SMALLINT NOT NULL DEFAULT 1 CHECK (days_before BETWEEN 0 AND 2),
    remind_at   TIME     NOT NULL DEFAULT TIME '20:00'
);

-- Nachweis je Aktivität, Tag und Person: ein Lauf verschickt nichts doppelt.
CREATE TABLE IF NOT EXISTS activities.reminder_delivery (
    activity_id   UUID        NOT NULL,
    activity_date DATE        NOT NULL,
    user_id       UUID        NOT NULL,
    trip_id       UUID        NOT NULL,
    sent_at       TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (activity_id, activity_date, user_id)
);
CREATE INDEX IF NOT EXISTS ix_activities_reminder_delivery_trip ON activities.reminder_delivery (trip_id);
