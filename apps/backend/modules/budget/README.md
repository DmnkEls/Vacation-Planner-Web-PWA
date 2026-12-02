# budget (Bounded Context)

Reisekosten einer Reise: Jede Ausgabe ist eine **Position** mit Kategorie, Titel, geschätztem und tatsächlichem
Betrag sowie **geplanten Zahlungen**. Daraus entstehen die Summen insgesamt und je Kategorie und die Liste der
offenen Fälligkeiten. Umgesetzt in #26 (Grundstock); seit #27 trägt jede Position ihre **Verteilung** unter den
Teilnehmern (gleichmäßig oder mit Anteilen). Die Rechnung „wer trägt was“ über alle Quellen macht das Modul
`costsplit` (ADR-0020); Ausgaben und ihre Ausgleichsvorschläge bleiben im Modul `expenses`.

## Struktur

| Paket | Inhalt |
|---|---|
| `domain` | `CostItem` (Aggregat) mit seinen `Payment`s und seiner Verteilung (`CostDistribution` aus `common`), `CostCategory`, `ReferenceType`, `BudgetSummary` |
| `application` | `BudgetService` (CRUD, Summen, Fristen), `BudgetDeadlines` (Fristen für Abnehmer außerhalb des Moduls), `BudgetCostSplit` (Quelle für `costsplit`), `TripDeletedHandler` |
| `infrastructure/persistence` | `CostItemRepositoryImpl` (JPA, Schema `budget`) mit `CostItemShareJpaRepository` für die Anteile |
| `interfaces/rest` | `BudgetController` mit `CostItemRequest`, `CostItemResponse`, `PaymentResponse`, `BudgetResponse` |
| `resources/db/migration/budget` | Flyway: `V1001__init_budget.sql` (Tabellen `budget.cost_items`, `budget.payments`), `V1002__migrate_payment_terms.sql`, `V1003__cost_item_split.sql`, `V1004__drop_trip_payment_terms.sql` (entfernt die alten Spalten an der Reise, #71) (`split_mode`, Tabelle `budget.cost_item_shares`) |

## API (`/api/v1/trips/{tripId}/budget`)

- `GET` – Positionen samt Zahlungen, Summen insgesamt (`total`) und je Kategorie (`categories`). Lesen dürfen
  alle Teilnehmer mit Blickrecht auf die Reise.
- `POST /items` (201) – Position anlegen.
- `PUT /items/{itemId}` – Position samt ihrer Zahlungen als Ganzes ersetzen.
- `DELETE /items/{itemId}` (204) – Position löschen.

Schreiben dürfen nur OWNER und EDITOR der Reise; wer die Reise nicht sehen darf, bekommt auch keine Position
(404 statt 403, damit die Existenz nicht verraten wird).

## Regeln

- **Kategorien:** `ACCOMMODATION`, `TRANSPORT`, `ACTIVITY`, `OTHER`.
- **Bezug auf Fachobjekte:** optional `referenceType` (`ACCOMMODATION`, `ROUTE`, `ACTIVITY`) und `referenceId` –
  ein loser Verweis ohne Fremdschlüssel; die Fachmodule bleiben Eigentümer ihrer Daten (ADR-0018).
- **Fremdwährung:** `estimate`/`actual` in beliebiger Währung, Umrechnung über den erfassten `exchangeRate`; alle
  Summen stehen zusätzlich in Reiserwährung (`…InTripCurrency`). Fremdwährung ohne Kurs → 422 (es wird kein Kurs
  nachgeladen, ADR-0015).
- **Was zählt:** `total` ist der Ist-Betrag, sobald einer erfasst ist, sonst die Schätzung; `open = total − paid`.
- **Umrechnung:** Zahlungen werden in der Währung der Position summiert und dann einmal umgerechnet – einzeln
  gerundet ließen zwei Teilzahlungen, die zusammen den Betrag ergeben, einen Cent offen (Review zu PR #52).
- **Reihenfolge:** Zahlungen stehen nach Fälligkeit (Datum, dann Id); neue Positionen erhalten die höchste
  vergebene Position + 1 (0 bei leerer Reise) – nach dem Löschen keiner doppelten Position.
- **Zahlungen:** höchstens 20 je Position. `paidOn`/`paidBy` kennzeichnen eine bezahlte Zahlung;
  `nextDueDate` und `nextDueAmountInTripCurrency` nennen die nächste *offene* Zahlung.
- **Verteilung (#27):** `splitMode` `EQUAL` (Standard, auch wenn das Feld fehlt) oder `SHARES` mit `shares`
  (`userId`, `weight` 1 bis 1000, höchstens 50) – ein Verhältnis unter den Teilnehmern. Anteile dürfen nur
  Teilnehmer der Reise tragen (422), mindestens einer braucht einen Anteil, ein Teilnehmer nur einen; das
  Feld `shares` ersetzt die bisherigen Anteile als Ganzes, wie die Zahlungen.
- **Grenze:** höchstens 200 Positionen je Reise.
- **Fehler:** `IllegalArgumentException` → 422, `IllegalStateException` (Grenzen) → 409, `NotFoundException` →
  404 – jeweils als Problem+JSON über den `GlobalExceptionHandler` in `bootstrap`.

## Verteilung

`BudgetCostSplit` implementiert den Port `CostSplitSource` (common) und meldet jede Position an das Modul
`costsplit`: zu tragen ist der Betrag, der zählt (Ist, sobald gebucht, sonst Schätzung) in Reiserwährung; gezahlt
hat, wer laut Zahlung bezahlt hat (`paidBy`); die Verteilung kommt von der Position. Die Regel „eine Position mit
Anteilen braucht mindestens einen Anteil“ prüft nur die Anwendung – PostgreSQL erlaubt in einem `CHECK` keine
Unterabfrage; fehlen die Zeilen, liest das Repository die Position als gleichmäßig. ADR-0020.

## Fristen

`BudgetDeadlines` implementiert den Port `TripDeadlines` (common) und liefert **alle** Zahlungen einer Reise,
früheste zuerst – auch die bezahlten, mit `doneOn = paidOn` (Art `BUDGET_PAYMENT`, `referenceId` = Zahlungs-Id,
Titel der Position, Betrag in Reiserwährung). Die Fristenliste (#22) zeigt bezahlte Zahlungen als erledigt und
lässt sich das Häkchen dort nicht nehmen. ADR-0019.

## Lebenszyklus

- **Reise gelöscht:** `TripDeletedHandler` (Bean `budgetTripDeletedHandler`) entfernt Positionen und Zahlungen
  der Reise.
- **Bestandsreisen:** `V1002` übernimmt die alte Zahlungsbedingung an der Reise einmalig in eine Position
  „Veranstalter (aus der Zahlungsbedingung übernommen)“ (Kategorie `OTHER`, Reiserwährung, Kurs 1); Beträge mit
  Fälligkeit werden zu offenen Zahlungen. Wiederholbar: Eine Reise bekommt die Position nur einmal.
  Die fünf alten Spalten an `trips.trips` sind mit `V1004` entfernt (#71). `V1005` benennt die Position in
  „Veranstalter“ um (der Klammerzusatz stand in Kosten und Fristen als Titel, #88).

## Tests

- `CostItemRepositoryImplTest` – Persistenz, insbesondere das Ersetzen der Zahlungen und Anteile beim Speichern.
- `BudgetCostSplitTest` – Positionen als `SplitCost`: Betrag, Bezahlt von, Verteilung in Reiserwährung.
- `BudgetServiceTest`, `CostItemTest` – Regeln für Position (höchste + 1), Frist-Bezug (Zahlung) und Umrechnung
  (summieren, dann einmal runden), je mit Regressionstest aus dem Review von PR #52.
- `BudgetFlowLocalIT` (in `bootstrap`) – den gesamten Fluss gegen die lokale Datenbank: Summen, Fristen,
  Ersetzen als Ganzes, Validierung, Grenzen, Zugriffsschutz, Löschen über das Ereignis, Migration.
