-- Koordinaten des Reiseziels (für Wetteranzeige); optional, bestehende Reisen bleiben gültig.
ALTER TABLE trips.trips
    ADD COLUMN IF NOT EXISTS latitude  DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;

ALTER TABLE trips.trips
    ADD CONSTRAINT chk_trips_coordinates CHECK (
        (latitude IS NULL AND longitude IS NULL)
        OR (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180));
