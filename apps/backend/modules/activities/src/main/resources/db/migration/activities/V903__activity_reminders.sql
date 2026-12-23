-- Erinnerungen an Ausflüge: „keine Erinnerung“ je Aktivität und der Nachweis, für welchen Tag schon erinnert wurde
-- (damit ein Lauf nach einem Neustart nichts doppelt verschickt).
CREATE TABLE IF NOT EXISTS activities.reminder_muted (
    activity_id UUID PRIMARY KEY,
    trip_id     UUID NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_activities_reminder_muted_trip ON activities.reminder_muted (trip_id);

CREATE TABLE IF NOT EXISTS activities.reminder_sent (
    activity_id   UUID        NOT NULL,
    activity_date DATE        NOT NULL,
    trip_id       UUID        NOT NULL,
    sent_at       TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (activity_id, activity_date)
);
CREATE INDEX IF NOT EXISTS ix_activities_reminder_sent_trip ON activities.reminder_sent (trip_id);
