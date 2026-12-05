-- Speisekarten Stufe 2 (#111): Gerichte mit Rubrik und deutschem Namen, nachts per Sprachmodell aus price_lines.
-- Preise und Währung stammen weiter aus Stufe 1 (Regel), nie aus dem Modell.
ALTER TABLE integrations.menu_cache ADD COLUMN IF NOT EXISTS menu_items TEXT;                     -- JSON: Gerichte
ALTER TABLE integrations.menu_cache ADD COLUMN IF NOT EXISTS classified_at TIMESTAMP WITH TIME ZONE; -- null = noch offen
