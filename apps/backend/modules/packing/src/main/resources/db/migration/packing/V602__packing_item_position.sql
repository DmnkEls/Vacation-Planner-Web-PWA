-- Packlisten-Vorlagen (#50): Einträge einer Packliste haben eine Reihenfolge, damit angehängte Vorlagen
-- ihre Folge behalten. Ältere Einträge stehen bei 0 und behalten ihre bisherige Folge.
-- Die Serie V6xx läuft out-of-order (siehe application.yml).
ALTER TABLE packing.packing_items ADD COLUMN IF NOT EXISTS position INTEGER NOT NULL DEFAULT 0;
