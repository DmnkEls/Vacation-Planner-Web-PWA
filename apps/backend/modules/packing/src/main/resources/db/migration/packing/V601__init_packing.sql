-- Schema für den Bounded Context „packing" (Packlisten).
CREATE SCHEMA IF NOT EXISTS packing;

CREATE TABLE IF NOT EXISTS packing.packing_items (
    id       UUID PRIMARY KEY,
    trip_id  UUID NOT NULL,
    text     VARCHAR(255) NOT NULL,
    checked  BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX IF NOT EXISTS idx_packing_trip ON packing.packing_items (trip_id);
