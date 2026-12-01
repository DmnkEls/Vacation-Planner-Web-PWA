-- Kostenverteilung (#27): Anteile je Kostenposition. Gleichmäßig (Standard) oder nach Gewichten je Teilnehmer.
ALTER TABLE budget.cost_items
    ADD COLUMN IF NOT EXISTS split_mode VARCHAR(16) NOT NULL DEFAULT 'EQUAL';
ALTER TABLE budget.cost_items
    ADD CONSTRAINT chk_budget_cost_items_split_mode CHECK (split_mode IN ('EQUAL', 'SHARES'));

CREATE TABLE IF NOT EXISTS budget.cost_item_shares (
    cost_item_id UUID    NOT NULL REFERENCES budget.cost_items (id) ON DELETE CASCADE,
    user_id      UUID    NOT NULL,
    weight       INTEGER NOT NULL,
    PRIMARY KEY (cost_item_id, user_id),
    CONSTRAINT chk_budget_cost_item_shares_weight CHECK (weight BETWEEN 1 AND 1000)
);
CREATE INDEX IF NOT EXISTS ix_budget_cost_item_shares_user ON budget.cost_item_shares (user_id);

-- Eine Position mit Anteilen braucht mindestens einen Anteil: das prüft die Anwendung (CostItemRequest,
-- BudgetService), weil PostgreSQL in einem CHECK keine Unterabfrage erlaubt. Fehlen die Zeilen, liest der
-- Rest die Position als gleichmäßig (CostItemRepositoryImpl.toDomain).
