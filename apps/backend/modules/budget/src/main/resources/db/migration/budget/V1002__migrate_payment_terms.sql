-- Die bisherige Zahlungsbedingung an der Reise wandert in Kostenpositionen (#26). Jede Reise mit An- oder
-- Restzahlung bekommt einmalig eine Position in Reiserwährung (Kurs 1); der Gesamtbetrag ist An- plus Restzahlung,
-- fehlt die Restzahlung, wird die Anzahlung über ihren Prozentsatz hochgerechnet (sonst nur die Anzahlung).
-- Beträge mit Fälligkeitsdatum werden zu geplanten Zahlungen – als offen, denn ob schon gezahlt wurde, hat die Reise
-- nicht erfasst. Die Spalten an der Reise bleiben vorerst stehen (Übersicht und Formular lesen sie noch); ihre
-- Abwahl ist ein eigener Schritt. Wiederholbar: eine Reise bekommt die Position nur einmal.
WITH legacy AS (
    SELECT id                           AS trip_id,
           currency,
           COALESCE(deposit_amount, 0)  AS deposit,
           deposit_due_date,
           COALESCE(balance_amount, 0)  AS balance,
           balance_due_date,
           COALESCE(deposit_percent, 0) AS deposit_percent
    FROM trips.trips
    WHERE COALESCE(deposit_amount, 0) > 0 OR COALESCE(balance_amount, 0) > 0
),
totals AS (
    SELECT *,
           CASE
               WHEN balance > 0 THEN deposit + balance
               WHEN deposit_percent > 0 THEN ROUND(deposit * 100 / deposit_percent, 2)
               ELSE deposit
           END AS total
    FROM legacy
),
new_items AS (
    INSERT INTO budget.cost_items (id, trip_id, position, category, title, currency, exchange_rate, estimate)
    SELECT gen_random_uuid(),
           t.trip_id,
           (SELECT COALESCE(MAX(ci.position), -1) + 1 FROM budget.cost_items ci WHERE ci.trip_id = t.trip_id),
           'OTHER',
           'Veranstalter (aus der Zahlungsbedingung übernommen)',
           t.currency,
           1,
           t.total
    FROM totals t
    WHERE t.total > 0
      AND NOT EXISTS (
          SELECT 1
          FROM budget.cost_items ci
          WHERE ci.trip_id = t.trip_id
            AND ci.title = 'Veranstalter (aus der Zahlungsbedingung übernommen)'
      )
    RETURNING id, trip_id
),
due AS (
    -- Die RETURNING-Zeilen tragen nur Spalten der neuen Position; An- und Restzahlung kommen aus der Reise.
    SELECT ni.id AS cost_item_id, t.deposit_due_date AS due_on, t.deposit AS amount
    FROM new_items ni
             JOIN totals t ON t.trip_id = ni.trip_id
    WHERE t.deposit > 0 AND t.deposit_due_date IS NOT NULL
    UNION ALL
    SELECT ni.id, t.balance_due_date, CASE WHEN t.balance > 0 THEN t.balance ELSE GREATEST(t.total - t.deposit, 0) END
    FROM new_items ni
             JOIN totals t ON t.trip_id = ni.trip_id
    WHERE CASE WHEN t.balance > 0 THEN t.balance ELSE GREATEST(t.total - t.deposit, 0) END > 0 AND t.balance_due_date IS NOT NULL
)
INSERT INTO budget.payments (id, cost_item_id, date, amount)
SELECT gen_random_uuid(), cost_item_id, due_on, amount
FROM due;
