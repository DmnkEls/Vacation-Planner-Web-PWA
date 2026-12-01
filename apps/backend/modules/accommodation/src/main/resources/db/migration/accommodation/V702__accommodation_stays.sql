-- #20: Unterkünfte der Reise – Zeitraum (Check-in/Check-out mit Uhrzeit), Adresse, Buchungsreferenz,
-- Kontakt und die gespeicherte Reihenfolge. Läuft out-of-order (siehe application.yml).
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS position          INTEGER      NOT NULL DEFAULT 0;
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS check_in_date     DATE;
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS check_in_time     TIME         WITHOUT TIME ZONE;
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS check_out_date    DATE;
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS check_out_time    TIME         WITHOUT TIME ZONE;
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS address           VARCHAR(300);
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS booking_reference VARCHAR(100);
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS contact_name      VARCHAR(100);
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS contact_phone     VARCHAR(40);
ALTER TABLE accommodation.accommodation_options ADD COLUMN IF NOT EXISTS contact_email     VARCHAR(200);

-- Bestehende Optionen behalten ihre bisherige Reihenfolge (Anlegezeitpunkt)
WITH ordered AS (
    SELECT id, row_number() OVER (PARTITION BY trip_id ORDER BY created_at, id) AS rn
    FROM accommodation.accommodation_options
)
UPDATE accommodation.accommodation_options o
SET position = ordered.rn
FROM ordered
WHERE ordered.id = o.id AND o.position = 0;

ALTER TABLE accommodation.accommodation_options ALTER COLUMN position DROP DEFAULT;

-- Pro Reise ist jede Position einmal vergeben. Die Prüfung wartet bis zum Commit: Beim Umsortieren
-- tauschen Unterkünfte ihre Positionen, und innerhalb der Transaktion trägt immer kurzzeitig eine
-- von ihnen die Position der anderen.
ALTER TABLE accommodation.accommodation_options
    ADD CONSTRAINT uq_accommodation_options_trip_position UNIQUE (trip_id, position) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE accommodation.accommodation_options
    ADD CONSTRAINT chk_acco_stay_dates CHECK ((check_in_date IS NULL) = (check_out_date IS NULL));
ALTER TABLE accommodation.accommodation_options
    ADD CONSTRAINT chk_acco_stay_order CHECK (check_in_date IS NULL OR check_out_date > check_in_date);
