-- Packliste teilen per Link (#211): wer den Link hat und angemeldet ist, sieht und bearbeitet die Packliste der
-- Reise, ohne Teilnehmer zu sein. Gespeichert wird nur ein SHA-256-Hash des Tokens; der Klartext erscheint einmal.
-- Der Eigentümer widerruft den Link über revoked_at. Serie V6xx läuft out-of-order (siehe application.yml).
CREATE TABLE IF NOT EXISTS packing.share_links (
    id          UUID        PRIMARY KEY,
    trip_id     UUID        NOT NULL,
    token_hash  CHAR(64)    NOT NULL,
    created_by  UUID        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ NULL,
    CONSTRAINT uq_packing_share_links_token UNIQUE (token_hash)
);
CREATE INDEX IF NOT EXISTS ix_packing_share_links_trip ON packing.share_links (trip_id);
