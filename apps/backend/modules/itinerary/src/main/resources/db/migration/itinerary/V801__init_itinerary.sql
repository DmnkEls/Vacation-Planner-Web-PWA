-- Schema für den Bounded Context „itinerary“: Strecken einer Reise (#21) – Anreise, Abreise und
-- Wege unterwegs mit Auto, Zug, Flugzeug oder Schiff. Läuft out-of-order (siehe application.yml),
-- weil andere Module schon höhere Versionsnummern haben.
CREATE SCHEMA IF NOT EXISTS itinerary;

CREATE TABLE IF NOT EXISTS itinerary.routes (
    id                   UUID PRIMARY KEY,
    trip_id              UUID                     NOT NULL,
    mode                 VARCHAR(20)              NOT NULL,
    -- Start: IATA-Code bei Flügen (wird über das Flughafen-Verzeichnis aufgelöst), sonst nur Name
    from_code            VARCHAR(3),
    from_name            VARCHAR(200),
    from_city            VARCHAR(200),
    from_latitude        NUMERIC(9, 6),
    from_longitude       NUMERIC(10, 6),
    from_resolved        BOOLEAN                  NOT NULL DEFAULT FALSE,
    -- Ziel
    to_code              VARCHAR(3),
    to_name              VARCHAR(200),
    to_city              VARCHAR(200),
    to_latitude          NUMERIC(9, 6),
    to_longitude         NUMERIC(10, 6),
    to_resolved          BOOLEAN                  NOT NULL DEFAULT FALSE,
    -- Wanduhrzeit und Offset getrennt: „09:35 Uhr in Hamburg“ bleibt 09:35, egal wer liest
    departure_local      TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    departure_offset     VARCHAR(6)               NOT NULL,
    arrival_local        TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    arrival_offset       VARCHAR(6)               NOT NULL,
    number               VARCHAR(50),
    booking_reference    VARCHAR(100),
    seat                 VARCHAR(50),
    luggage              VARCHAR(200),
    -- Kosten in der erfassten Währung; Fremdwährung mit erfasstem Kurs zur Reiserwährung
    cost_amount          NUMERIC(14, 2),
    cost_currency        VARCHAR(3),
    cost_exchange_rate   NUMERIC(18, 8),
    link                 VARCHAR(2000),
    notes                VARCHAR(2000),
    created_at           TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT now(),
    CONSTRAINT chk_rte_mode CHECK (mode IN ('CAR', 'TRAIN', 'FLIGHT', 'FERRY', 'OTHER')),
    CONSTRAINT chk_rte_offset CHECK (departure_offset ~ '^[+-][0-9]{2}:[0-9]{2}$'
                                     AND arrival_offset ~ '^[+-][0-9]{2}:[0-9]{2}$'),
    -- Ankunft nie vor Abfahrt (gerechnet als Zeitpunkte)
    CONSTRAINT chk_rte_arrival CHECK (
        departure_local - departure_offset::interval <= arrival_local - arrival_offset::interval),
    -- Flüge starten und landen an verschiedenen Flughäfen mit IATA-Code; alles andere braucht Namen
    CONSTRAINT chk_rte_flight_codes CHECK (
        mode <> 'FLIGHT' OR (from_code IS NOT NULL AND to_code IS NOT NULL AND from_code <> to_code)),
    CONSTRAINT chk_rte_place_named CHECK (mode = 'FLIGHT' OR (from_name IS NOT NULL AND to_name IS NOT NULL)),
    CONSTRAINT chk_rte_cost_amount CHECK (cost_amount IS NULL OR cost_amount > 0),
    CONSTRAINT chk_rte_cost_currency CHECK (cost_currency IS NULL OR cost_currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_rte_cost_exchange_rate CHECK (cost_exchange_rate IS NULL OR cost_exchange_rate > 0)
);

CREATE INDEX IF NOT EXISTS ix_routes_trip
    ON itinerary.routes (trip_id, departure_local, created_at);
