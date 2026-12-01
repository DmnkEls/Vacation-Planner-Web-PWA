-- Bounded Context „notifications“ (#22, #28): ein Eintrag je ausgelöster Erinnerung – zuerst nur die der
-- Fristenliste. Zustellung per Web Push und Einstellungen je Reise kommen mit #28; bis dahin liest das Frontend
-- die Einträge über GET /api/v1/trips/{tripId}/notifications.
-- Die Serie V9xx läuft out-of-order (siehe application.yml).
-- Flyway legt das Schema an, Hibernate prüft es beim Start nur (ddl-auto=validate).
CREATE SCHEMA IF NOT EXISTS notifications;

CREATE TABLE IF NOT EXISTS notifications.notifications (
    id          UUID PRIMARY KEY,
    event_id    UUID          NOT NULL,
    trip_id     UUID          NOT NULL,
    type        VARCHAR(64)   NOT NULL,
    title       VARCHAR(255)  NOT NULL,
    body        VARCHAR(1000) NOT NULL,
    due_on      DATE,
    amount      NUMERIC(14, 2),
    currency    VARCHAR(3),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_notifications_event UNIQUE (event_id)
);

CREATE INDEX IF NOT EXISTS ix_notifications_trip ON notifications.notifications (trip_id, created_at DESC);
