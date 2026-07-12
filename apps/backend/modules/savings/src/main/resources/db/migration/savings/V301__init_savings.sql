-- Schema für den Bounded Context „savings" (Flagship-Feature: Sparplan).
CREATE SCHEMA IF NOT EXISTS savings;

CREATE TABLE IF NOT EXISTS savings.savings_plans (
    id            UUID PRIMARY KEY,
    trip_id       UUID NOT NULL,
    user_id       UUID NOT NULL,
    target_amount NUMERIC(12, 2) NOT NULL,
    deadline      DATE NOT NULL,
    monthly_rate  NUMERIC(12, 2) NOT NULL,
    currency      VARCHAR(3)  NOT NULL DEFAULT 'EUR',
    saved_amount  NUMERIC(12, 2) NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_savings_trip_user
    ON savings.savings_plans (trip_id, user_id);
CREATE INDEX IF NOT EXISTS idx_savings_trip
    ON savings.savings_plans (trip_id);
