-- Speisekarten: Bei mehreren Preisen stand oft der für die halbe Portion ohne Hinweis da, manche Namen und Übersetzungen
-- waren falsch. Ein Ergebnis gilt sonst 30 Tage; darum alle gelesenen Karten in der nächsten Nacht neu auswerten.
-- Ohne Zeitpunkt der Anfrage kommen sie nach den gewünschten Restaurants dran.
UPDATE integrations.menu_cache
SET status = 'QUEUED', menu_items = NULL, classified_at = NULL, price_lines = NULL
WHERE status IN ('OK', 'NO_PRICES', 'NO_MENU');
