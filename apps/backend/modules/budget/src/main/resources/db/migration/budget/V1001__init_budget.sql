-- Bounded Context „budget“ (#26): Kostenpositionen je Reise mit Soll- und Ist-Betrag in der erfassten Währung
-- samt Kurs, dazu die An- und Restzahlungen. Die Serie V10xx läuft out-of-order (siehe application.yml).
-- Flyway legt das Schema an, Hibernate prüft es beim Start nur (ddl-auto=validate).
CREATE SCHEMA IF NOT EXISTS budget;

CREATE TABLE IF NOT EXISTS budget.cost_items (
    id             UUID PRIMARY KEY,
    trip_id        UUID          NOT NULL,
    position       INTEGER       NOT NULL,
    category       VARCHAR(32)   NOT NULL,
    title          VARCHAR(255)  NOT NULL,
    reference_type VARCHAR(32),
    reference_id   UUID,
    currency       VARCHAR(3)    NOT NULL,
    exchange_rate  NUMERIC(12, 6) NOT NULL DEFAULT 1,
    estimate       NUMERIC(14, 2),
    actual         NUMERIC(14, 2),
    booked_by      UUID,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT chk_budget_cost_items_estimate CHECK (estimate IS NULL OR estimate > 0),
    CONSTRAINT chk_budget_cost_items_actual CHECK (actual IS NULL OR actual > 0),
    CONSTRAINT chk_budget_cost_items_amount CHECK (estimate IS NOT NULL OR actual IS NOT NULL),
    CONSTRAINT chk_budget_cost_items_reference CHECK ((reference_type IS NULL) = (reference_id IS NULL)),
    CONSTRAINT chk_budget_cost_items_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_budget_cost_items_exchange_rate CHECK (exchange_rate > 0)
);

CREATE INDEX IF NOT EXISTS ix_budget_cost_items_trip ON budget.cost_items (trip_id, position);

CREATE TABLE IF NOT EXISTS budget.payments (
    id           UUID PRIMARY KEY,
    cost_item_id UUID          NOT NULL REFERENCES budget.cost_items (id) ON DELETE CASCADE,
    date         DATE          NOT NULL,
    amount       NUMERIC(14, 2) NOT NULL,
    paid_on      DATE,
    paid_by      UUID,
    CONSTRAINT chk_budget_payments_amount CHECK (amount > 0),
    CONSTRAINT chk_budget_payments_paid CHECK ((paid_on IS NULL) = (paid_by IS NULL))
);

CREATE INDEX IF NOT EXISTS ix_budget_payments_cost_item ON budget.payments (cost_item_id);
CREATE INDEX IF NOT EXISTS ix_budget_payments_open_due ON budget.payments (date) WHERE paid_on IS NULL;
