-- Restaurants in der Nähe (#24): Overpass ist für gelegentliche Abrufe gedacht (ADR-0015) – deshalb bleibt das
-- Ergebnis je Umkreis einen Tag lang stehen. Gespeichert werden nur Koordinaten, Umkreis, Zeitzone am Ort und die
-- gekürzte Trefferliste als JSON; nichts davon gehört zu einer Reise oder einer Person.
-- Die Serie V13xx läuft out-of-order (siehe application.yml).
-- Flyway legt das Schema an, Hibernate prüft es beim Start nur (ddl-auto=validate).
CREATE SCHEMA IF NOT EXISTS integrations;

CREATE TABLE IF NOT EXISTS integrations.overpass_cache (
    cache_key   VARCHAR(64)              NOT NULL PRIMARY KEY, -- Umkreis + gerundete Koordinaten, z. B. r1000:38.7167:-9.1333
    latitude    DOUBLE PRECISION         NOT NULL,
    longitude   DOUBLE PRECISION         NOT NULL,
    radius_m    INTEGER                  NOT NULL,
    zone_id     VARCHAR(64),                                    -- Zeitzone am Ort (für „jetzt geöffnet“); null, wenn nicht ermittelbar
    fetched_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    payload     TEXT                     NOT NULL                -- Trefferliste als JSON (OpenStreetMap, ODbL)
);
