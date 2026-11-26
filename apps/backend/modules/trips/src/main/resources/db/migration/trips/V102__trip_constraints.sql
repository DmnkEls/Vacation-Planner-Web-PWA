-- Konsistenzregeln aus der Domäne zusätzlich in der Datenbank absichern (ADR-0011).
-- NOT VALID: gilt für neue und geänderte Zeilen; Altdaten blockieren die Migration nicht.
ALTER TABLE trips.trips
    ADD CONSTRAINT chk_trips_currency CHECK (currency ~ '^[A-Z]{3}$') NOT VALID;
ALTER TABLE trips.trips
    ADD CONSTRAINT chk_trips_period CHECK (start_date IS NULL OR end_date IS NULL OR end_date >= start_date) NOT VALID;
ALTER TABLE trips.trips
    ADD CONSTRAINT chk_trips_title CHECK (length(btrim(title)) > 0) NOT VALID;
