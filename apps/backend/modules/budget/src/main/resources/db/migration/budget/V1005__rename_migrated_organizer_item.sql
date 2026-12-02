-- #88: V1002 hat aus der alten Zahlungsbedingung einer Reise eine Kostenposition mit dem Titel
-- „Veranstalter (aus der Zahlungsbedingung übernommen)“ angelegt. Der Klammerzusatz erklärt die Migration,
-- nicht die Position, und steht in Kosten und Fristen als großer Titel. Nur unveränderte Titel umbenennen.
UPDATE budget.cost_items
   SET title = 'Veranstalter'
 WHERE title = 'Veranstalter (aus der Zahlungsbedingung übernommen)';
