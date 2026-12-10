-- Kreuzfahrt: Hafenplan einer Unterkunft (das Schiff). Je Tag ein Hafen mit Liegezeit oder ein Seetag
-- (ohne Hafen). Wetter, Ideen und Restaurants richten sich an diesen Tagen nach dem Hafen statt nach
-- dem Ort der Unterkunft. Läuft out-of-order (siehe application.yml).
CREATE TABLE IF NOT EXISTS accommodation.port_calls (
    option_id      UUID          NOT NULL REFERENCES accommodation.accommodation_options (id) ON DELETE CASCADE,
    call_date      DATE          NOT NULL,
    place_name     VARCHAR(200),
    latitude       NUMERIC(9, 6),
    longitude      NUMERIC(10, 6),
    arrival_time   TIME WITHOUT TIME ZONE,
    departure_time TIME WITHOUT TIME ZONE,
    PRIMARY KEY (option_id, call_date),
    -- Seetag: weder Hafen noch Koordinaten noch Zeiten
    CONSTRAINT chk_port_call_sea_day CHECK (
        place_name IS NOT NULL OR (latitude IS NULL AND longitude IS NULL AND arrival_time IS NULL AND departure_time IS NULL)),
    CONSTRAINT chk_port_call_coords CHECK ((latitude IS NULL) = (longitude IS NULL))
);
