-- Gerichte ohne Namen: Stand der Preis auf der Webseite in einer eigenen Zeile, erfand das Sprachmodell den Namen dazu.
-- Alle ausgewerteten Karten verwerfen und in der nächsten Nacht neu lesen; ohne Zeitpunkt der Anfrage kommen sie zuletzt.
UPDATE integrations.menu_cache
SET status = 'QUEUED', menu_items = NULL, classified_at = NULL, price_lines = NULL
WHERE status = 'OK';
