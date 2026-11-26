-- Outbox härten (ADR-0009) + Inbox für idempotente Konsumenten (ADR-0010).

ALTER TABLE messaging.outbox_events ADD COLUMN IF NOT EXISTS aggregate_id     UUID;
ALTER TABLE messaging.outbox_events ADD COLUMN IF NOT EXISTS next_attempt_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now();
ALTER TABLE messaging.outbox_events ADD COLUMN IF NOT EXISTS last_error       TEXT;
-- Dead Letter: nach zu vielen Fehlversuchen aufgegeben, wartet auf manuelle Prüfung
ALTER TABLE messaging.outbox_events ADD COLUMN IF NOT EXISTS dead             BOOLEAN NOT NULL DEFAULT FALSE;

-- Der Relay fragt nur offene, fällige Einträge ab → kleiner Teil-Index statt (published, created_at)
CREATE INDEX IF NOT EXISTS idx_outbox_due
    ON messaging.outbox_events (next_attempt_at)
    WHERE published = FALSE AND dead = FALSE;

-- Pro Konsument wird jede Event-ID höchstens einmal verarbeitet.
CREATE TABLE IF NOT EXISTS messaging.processed_events (
    consumer     VARCHAR(200) NOT NULL,
    event_id     UUID         NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);
