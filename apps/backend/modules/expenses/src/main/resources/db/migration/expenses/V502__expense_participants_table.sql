-- Beteiligte einer Ausgabe als eigene Tabelle statt CSV-Spalte (ADR-0012).

CREATE TABLE IF NOT EXISTS expenses.expense_participants (
    expense_id UUID NOT NULL REFERENCES expenses.expenses (id) ON DELETE CASCADE,
    user_id    UUID NOT NULL,
    PRIMARY KEY (expense_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_expense_participants_user ON expenses.expense_participants (user_id);

-- Bestehende CSV-Werte übernehmen (leere Einträge und Duplikate werden ignoriert).
INSERT INTO expenses.expense_participants (expense_id, user_id)
SELECT e.id, btrim(p.value)::uuid
  FROM expenses.expenses e
  CROSS JOIN LATERAL string_to_table(e.participants, ',') AS p(value)
 WHERE btrim(p.value) <> ''
ON CONFLICT DO NOTHING;

ALTER TABLE expenses.expenses DROP COLUMN participants;

ALTER TABLE expenses.expenses
    ADD CONSTRAINT chk_expenses_amount_positive CHECK (amount > 0) NOT VALID;
