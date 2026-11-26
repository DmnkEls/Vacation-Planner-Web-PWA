-- Optimistic Locking: parallele Änderungen am selben Trip erkennen statt überschreiben.
ALTER TABLE trips.trips ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
