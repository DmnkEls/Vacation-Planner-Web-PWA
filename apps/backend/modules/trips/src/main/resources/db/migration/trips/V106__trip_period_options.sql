-- Mögliche Zeiträume einer Reise (#17): Ideen sammeln Alternativen, höchstens einer ist bevorzugt.
-- Läuft out-of-order (siehe application.yml), weil andere Module schon höhere Versionsnummern haben.
CREATE TABLE IF NOT EXISTS trips.trip_period_options (
    id          UUID PRIMARY KEY,
    trip_id     UUID NOT NULL REFERENCES trips.trips(id) ON DELETE CASCADE,
    start_date  DATE NOT NULL,
    end_date    DATE NOT NULL,
    preferred   BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_trip_period_options_period CHECK (end_date >= start_date)
);

-- Höchstens ein bevorzugter Zeitraum je Reise (partieller Unique-Index).
CREATE UNIQUE INDEX IF NOT EXISTS uq_trip_period_options_preferred
    ON trips.trip_period_options (trip_id) WHERE preferred;

CREATE INDEX IF NOT EXISTS ix_trip_period_options_trip
    ON trips.trip_period_options (trip_id, start_date);
