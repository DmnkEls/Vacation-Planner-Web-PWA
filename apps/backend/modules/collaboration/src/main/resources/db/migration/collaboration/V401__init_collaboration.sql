-- Schema für den Bounded Context „collaboration" (Teilen, Rollen/ACLs).
CREATE SCHEMA IF NOT EXISTS collaboration;

CREATE TABLE IF NOT EXISTS collaboration.participants (
    trip_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role    VARCHAR(32) NOT NULL,
    PRIMARY KEY (trip_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_participants_trip ON collaboration.participants (trip_id);
