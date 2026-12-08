-- Flugstatus (#159): je Flug einer Reise der zuletzt abgefragte Stand. Zeiten stehen als ISO-8601-Text mit Offset am Ort
-- (Flughafen), damit „11:25 Uhr in Frankfurt“ das bleibt, egal wo gelesen wird. Die Serie V13xx läuft out-of-order.
CREATE TABLE IF NOT EXISTS integrations.flight_status (
    route_id            UUID PRIMARY KEY,
    trip_id             UUID         NOT NULL,
    flight              VARCHAR(12)  NOT NULL,
    state               VARCHAR(30),                       -- Rohwert des Anbieters; leer, wenn er den Flug nicht kennt
    cancelled           BOOLEAN      NOT NULL DEFAULT FALSE,
    diverted            BOOLEAN      NOT NULL DEFAULT FALSE,
    departed            BOOLEAN      NOT NULL DEFAULT FALSE,
    arrived             BOOLEAN      NOT NULL DEFAULT FALSE,
    planned_departure   VARCHAR(40)  NOT NULL,             -- wie der Nutzer ihn eingetragen hat
    planned_arrival     VARCHAR(40)  NOT NULL,
    expected_departure  VARCHAR(40),                       -- tatsächlich, sonst geschätzt, sonst nach Flugplan
    expected_arrival    VARCHAR(40),
    departure_gate      VARCHAR(20),
    departure_terminal  VARCHAR(20),
    arrival_terminal    VARCHAR(20),
    notified_departure  VARCHAR(40),                       -- Stand, über den zuletzt benachrichtigt wurde
    notified_arrival    VARCHAR(40),
    notified_state      VARCHAR(20),
    checked_at          TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS flight_status_trip ON integrations.flight_status (trip_id);

-- Abfragen je Monat: harte Obergrenze, damit der kostenlose Tarif des Anbieters nie überschritten wird.
CREATE TABLE IF NOT EXISTS integrations.flight_quota (
    month  VARCHAR(7) PRIMARY KEY,  -- JJJJ-MM
    used   INT        NOT NULL
);
