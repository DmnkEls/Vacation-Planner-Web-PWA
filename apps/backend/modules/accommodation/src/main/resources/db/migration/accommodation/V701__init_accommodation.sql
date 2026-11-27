-- Schema für den Bounded Context „accommodation“: Unterkunfts-Optionen einer Reise (#19).
-- Läuft out-of-order (siehe application.yml), weil andere Module schon höhere Versionsnummern haben.
CREATE SCHEMA IF NOT EXISTS accommodation;

CREATE TABLE IF NOT EXISTS accommodation.accommodation_options (
    id                       UUID PRIMARY KEY,
    trip_id                  UUID NOT NULL,
    name                     VARCHAR(200)  NOT NULL,
    place_name               VARCHAR(200),
    latitude                 NUMERIC(9, 6),
    longitude                NUMERIC(10, 6),
    link                     VARCHAR(2000),
    -- Preis in der erfassten Währung: gesamt oder je Nacht; Fremdwährung mit erfasstem Kurs zur Reiserwährung
    amount                   NUMERIC(14, 2),
    price_unit               VARCHAR(10),
    nights                   INTEGER,
    currency                 VARCHAR(3),
    exchange_rate            NUMERIC(18, 8),
    free_cancellation_until  DATE,
    cancellation_terms       VARCHAR(500),
    board                    VARCHAR(20)   NOT NULL DEFAULT 'NONE',
    notes                    VARCHAR(2000),
    status                   VARCHAR(20)   NOT NULL DEFAULT 'WATCHING',
    created_at               TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT chk_acco_amount CHECK (amount IS NULL OR amount > 0),
    CONSTRAINT chk_acco_nights CHECK (nights IS NULL OR nights >= 1),
    CONSTRAINT chk_acco_currency CHECK (currency IS NULL OR currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_acco_exchange_rate CHECK (exchange_rate IS NULL OR exchange_rate > 0)
);

CREATE INDEX IF NOT EXISTS ix_accommodation_options_trip
    ON accommodation.accommodation_options (trip_id, created_at);
CREATE INDEX IF NOT EXISTS ix_accommodation_options_trip_status
    ON accommodation.accommodation_options (trip_id, status);
