-- Fahrplanabfragen bei Transitland (#17) je Monat: harte Obergrenze, damit der kostenlose Tarif nie überschritten wird.
CREATE TABLE IF NOT EXISTS integrations.transit_quota (
    month  VARCHAR(7) PRIMARY KEY,  -- JJJJ-MM
    used   INT        NOT NULL
);
