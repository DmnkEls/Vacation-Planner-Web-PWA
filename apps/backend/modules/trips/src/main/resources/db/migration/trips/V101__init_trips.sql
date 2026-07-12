-- Schema für den Bounded Context „trips" (schema-per-module).
-- Flyway läuft im Bootstrap; Hibernate ddl-auto=validate prüft nur gegen dieses Schema.
CREATE SCHEMA IF NOT EXISTS trips;

CREATE TABLE IF NOT EXISTS trips.trips (
    id                 UUID PRIMARY KEY,
    title              VARCHAR(255) NOT NULL,
    destination        VARCHAR(255),
    start_date         DATE,
    end_date           DATE,
    status             VARCHAR(32)  NOT NULL,
    currency           VARCHAR(3)   NOT NULL,
    organizer_id       UUID,
    deposit_amount     NUMERIC(12, 2),
    deposit_percent    NUMERIC(5, 2),
    deposit_due_date   DATE,
    balance_amount     NUMERIC(12, 2),
    balance_due_date   DATE
);
