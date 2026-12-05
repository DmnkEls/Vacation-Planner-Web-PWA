-- Speisekarten (#116): Ergebnis der nächtlichen Auswertung je Restaurant (OpenStreetMap-Objekt). Gespeichert werden
-- nur Website, Link zur Karte, erkannte Preise und daraus die Preiskategorie – nichts gehört zu einer Reise oder Person.
-- Stufe 2 (#111) liest später die Preiszeilen (price_lines) und ergänzt Rubriken und Übersetzungen per Sprachmodell.
CREATE TABLE IF NOT EXISTS integrations.menu_cache (
    osm_id        VARCHAR(40)              NOT NULL PRIMARY KEY, -- z. B. node/123456
    website       VARCHAR(500),
    latitude      DOUBLE PRECISION,
    longitude     DOUBLE PRECISION,
    status        VARCHAR(20)              NOT NULL,             -- QUEUED, OK, NO_MENU, NO_PRICES, BLOCKED, ERROR
    menu_url      VARCHAR(500),
    currency      VARCHAR(3),
    price_count   INTEGER,
    price_typical NUMERIC(12, 2),                                -- oberes Viertel der Preise in Ortswährung (≈ Hauptgerichte)
    price_level   SMALLINT,                                      -- 1–4 (€–€€€€), aus price_typical in Euro
    price_lines   TEXT,                                          -- JSON: Zeilen mit Preisen, höchstens 80, für Stufe 2
    requested_at  TIMESTAMP WITH TIME ZONE,                      -- auf Wunsch angestoßen; nachts zuerst dran
    checked_at    TIMESTAMP WITH TIME ZONE                       -- letzte Auswertung; null = noch nie
);

CREATE INDEX IF NOT EXISTS menu_cache_due ON integrations.menu_cache (status, requested_at, checked_at);
