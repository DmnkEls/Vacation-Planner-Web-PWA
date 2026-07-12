-- Schema für den Bounded Context „expenses" (Kosten-Teilung).
CREATE SCHEMA IF NOT EXISTS expenses;

CREATE TABLE IF NOT EXISTS expenses.expenses (
    id           UUID PRIMARY KEY,
    trip_id      UUID NOT NULL,
    payer_id     UUID NOT NULL,
    amount       NUMERIC(12, 2) NOT NULL,
    description  VARCHAR(500),
    date         DATE NOT NULL,
    participants TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_expenses_trip ON expenses.expenses (trip_id);
