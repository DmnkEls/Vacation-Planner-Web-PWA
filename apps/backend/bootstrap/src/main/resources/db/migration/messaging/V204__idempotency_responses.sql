-- Idempotenz mit gespeicherter Antwort (#74): Eine Wiederholung bekommt die ursprüngliche Antwort (Status und
-- Body), damit der Client z. B. die vom Server vergebene ID erfährt. Der Key gehört zu genau einer Anfrage
-- (Nutzer, Methode, Pfad); solange die erste Anfrage läuft, steht er auf IN_PROGRESS.
-- Bestehende Zeilen (vor dieser Migration) haben keine gespeicherte Antwort: state = DONE, status = NULL –
-- der Filter beantwortet sie wie bisher mit 409 + Idempotent-Replay.
ALTER TABLE messaging.idempotency_keys
    ADD COLUMN IF NOT EXISTS owner         VARCHAR(100),
    ADD COLUMN IF NOT EXISTS method        VARCHAR(10),
    ADD COLUMN IF NOT EXISTS path          VARCHAR(500),
    ADD COLUMN IF NOT EXISTS state         VARCHAR(16) NOT NULL DEFAULT 'DONE',
    ADD COLUMN IF NOT EXISTS status        INTEGER,
    ADD COLUMN IF NOT EXISTS content_type  VARCHAR(100),
    ADD COLUMN IF NOT EXISTS response_body BYTEA;
