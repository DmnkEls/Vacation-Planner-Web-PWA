# budget (Bounded Context)

Reisekosten einer Reise: Jede Ausgabe ist eine **Position** mit Kategorie, Titel, geschätztem und tatsächlichem
Betrag sowie **geplanten Zahlungen**. Daraus entstehen die Summen insgesamt und je Kategorie und die Liste der
offenen Fälligkeiten. Umgesetzt in #26 (Grundstock); die Aufteilung unter den Teilnehmern („wer schuldet wem“)
ist das separate Modul `expenses`.

## Struktur

| Paket | Inhalt |
|---|---|
| `domain` | `CostItem` (Aggregat) mit seinen `Payment`s, `CostCategory`, `ReferenceType`, `BudgetSummary` |
| `application` | `BudgetService` (CRUD, Summen, Fristen), `BudgetDeadlines` (Fristen für Abnehmer außerhalb des Moduls), `TripDeletedHandler` |
| `infrastructure/persistence` | `CostItemRepositoryImpl` (JDBC, Schema `budget`) |
| `interfaces/rest` | `BudgetController` mit `CostItemRequest`, `CostItemResponse`, `PaymentResponse`, `BudgetResponse` |
| `resources/db/migration/budget` | Flyway: `V1001__init_budget.sql` (Tabellen `budget.cost_items`, `budget.payments`), `V1002__migrate_payment_terms.sql` |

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
- **Grenze:** höchstens 200 Positionen je Reise.
- **Fehler:** `IllegalArgumentException` → 422, `IllegalStateException` (Grenzen) → 409, `NotFoundException` →
  404 – jeweils als Problem+JSON über den `GlobalExceptionHandler` in `bootstrap`.

## Fristen

`BudgetDeadlines.deadlines(tripId)` liefert alle offenen Zahlungen einer Reise, früheste zuerst: Datum, Art,
`referenceId`, Titel der Position und Betrag in Reiserwährung. `referenceId` ist die Id der **Zahlung**, nicht der
Position – An- und Restzahlung derselben Position sind sonst zwei Fristen mit gleichem Schlüssel (Review zu PR #52).
Bezahlte Zahlungen fehlen. Vorgesehen als Grundlage für die Fristenliste (#22).

## Lebenszyklus

- **Reise gelöscht:** `TripDeletedHandler` (Bean `budgetTripDeletedHandler`) entfernt Positionen und Zahlungen
  der Reise.
- **Bestandsreisen:** `V1002` übernimmt die alte Zahlungsbedingung an der Reise einmalig in eine Position
  „Veranstalter (aus der Zahlungsbedingung übernommen)“ (Kategorie `OTHER`, Reiserwährung, Kurs 1); Beträge mit
  Fälligkeit werden zu offenen Zahlungen. Wiederholbar: Eine Reise bekommt die Position nur einmal.

## Tests

- `CostItemRepositoryImplTest` – Persistenz, insbesondere das Ersetzen der Zahlungen beim Speichern.
- `BudgetServiceTest`, `CostItemTest` – Regeln für Position (höchste + 1), Frist-Bezug (Zahlung) und Umrechnung
  (summieren, dann einmal runden), je mit Regressionstest aus dem Review von PR #52.
- `BudgetFlowLocalIT` (in `bootstrap`) – den gesamten Fluss gegen die lokale Datenbank: Summen, Fristen,
  Ersetzen als Ganzes, Validierung, Grenzen, Zugriffsschutz, Löschen über das Ereignis, Migration.
