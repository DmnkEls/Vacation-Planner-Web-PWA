-- Schema für den Bounded Context „activities“: Aktivitäten und Ausflüge je Reisetag (#23).
-- Läuft out-of-order (siehe application.yml), weil andere Module schon höhere Versionsnummern haben.
CREATE SCHEMA IF NOT EXISTS activities;
CREATE TABLE IF NOT EXISTS activities.activity (
    id              UUID PRIMARY KEY,
    trip_id         UUID           NOT NULL,
    activity_date   DATE           NOT NULL,
    -- leer = Idee ohne feste Uhrzeit
    start_time      TIME,
    title           VARCHAR(200)   NOT NULL,
    category        VARCHAR(20)    NOT NULL DEFAULT 'OTHER',
    place_name      VARCHAR(200),
    latitude        NUMERIC(9, 6),
    longitude       NUMERIC(10, 6),
    -- Kosten in der erfassten Währung; Fremdwährung mit erfasstem Kurs zur Reiserwährung
    amount          NUMERIC(14, 2),
    currency        VARCHAR(3),
    exchange_rate   NUMERIC(18, 8),
    booking_status  VARCHAR(10)    NOT NULL DEFAULT 'OPEN',
    link            VARCHAR(2000),
    notes           VARCHAR(2000),
    -- Reihenfolge innerhalb des Tages
    position        INTEGER        NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT chk_act_amount CHECK (amount IS NULL OR amount > 0),
    CONSTRAINT chk_act_currency CHECK (currency IS NULL OR currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_act_exchange_rate CHECK (exchange_rate IS NULL OR exchange_rate > 0),
    CONSTRAINT chk_act_position CHECK (position >= 0)
);
CREATE INDEX IF NOT EXISTS ix_activity_trip
    ON activities.activity (trip_id, activity_date, position);
