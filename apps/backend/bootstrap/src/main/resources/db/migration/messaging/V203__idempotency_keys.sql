-- Idempotenz für Änderungen, die ein Client offline erfasst und später (ggf. mehrfach) sendet.
CREATE TABLE IF NOT EXISTS messaging.idempotency_keys (
    key        VARCHAR(100) PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_idempotency_created ON messaging.idempotency_keys (created_at);
