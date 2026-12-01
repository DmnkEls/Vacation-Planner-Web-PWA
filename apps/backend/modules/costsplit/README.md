# costsplit (Bounded Context)

Wer trägt welche Kosten einer Reise (#27): Die Sicht **je Person** (Soll, gezahlt, offen, Differenz), die
**Ausgleichsliste** über alle Quellen und der **Sparvorschlag** je Person. Das Modul hat keinen Datenbestand –
es fragt bei jedem Lesen alle Quellen, die Teilnehmer und die Eckdaten der Reise ab und rechnet (ADR-0020).

## Struktur

| Paket | Inhalt |
|---|---|
| `domain` | `CostSplitCalculator` (Rechnung je Person, Ausgleichsliste, Monatsrate) mit `Person` und `Result` |
| `application` | `CostSplitService` (fragt alle `CostSplitSource` ab, liefert Bezugstag und Eckdaten) |
| `interfaces/rest` | `CostSplitController` mit `CostSplitResponse`, `PersonResponse`, `TransferResponse` |

Die Bausteine, die mehrere Module brauchen, liegen in `common` (Modul `common`, Paket `domain`): `SplitMode`,
`CostDistribution`, `SplitCost`, der Port `CostSplitSource`, `SettlementPlanner` und `Money.allocate(List)`.

## Quellen (Port `CostSplitSource`)

| Implementierung | Modul | Meldet |
|---|---|---|
| `BudgetCostSplit` | `budget` | jede Kostenposition: Gesamtbetrag (Ist, sonst Schätzung) in Reiserwährung, bezahlter Betrag über `Payment.paidBy`, die an der Position gespeicherte Verteilung |
| `ExpensesCostSplit` | `expenses` | jede Ausgabe: Betrag voll vom Zahler getragen, gleichmäßig auf die Beteiligten |

## API (`/api/v1/trips/{tripId}/cost-split`)

- `GET` – `currency` (Reiserwährung), `today` (Bezugstag), `persons` und `transfers`. Lesen dürfen alle
  Teilnehmer mit Blickrecht; wer die Reise nicht sehen darf, bekommt 404 statt 403. Einen Schreibzugriff gibt es
  nicht: Anteile stehen an den Kostenpositionen (`PUT …/budget/items/{itemId}` mit `splitMode` und `shares`),
  Ausgaben bleiben Ausgaben.

Je Person (`persons`, in der Reihenfolge der Teilnehmer, Zahler von außerhalb am Ende): `userId`, `share` (Soll),
`paid` (selbst gezahlt), `open`, `difference` (= `paid` − Anteil am bereits Bezahlten; positiv: bekommt zurück,
negativ: zahlt ein), `savingsTarget`, `savingsRate` (Monatsrate, `null` ohne Reisebeginn oder ohne Sparziel),
`savingsDeadline` (Reisebeginn). Je Überweisung (`transfers`): `from`, `to`, `amount`.

## Regeln

- **Aufteilung auf Cent:** `Betrag × Gewicht / Summe` abgerundet, Rest-Cents der Reihe nach an die ersten Teile
  mit Gewicht – die Teile ergeben zusammen den Betrag (`Money.allocate(List<Integer>)`). Gleiche Rechnung im
  Frontend für Mock und Formular-Vorschau (`apps/frontend/src/lib/costSplit.ts`).
- **Personen:** Teilnehmer der Reise; Zahler außerhalb der Teilnehmerliste stehen am Ende – sie bekommen Geld
  zurück und tragen nichts. Anteile zählen nur für aktuelle Teilnehmer; ist jeder mit Anteil ausgetreten, teilen
  die Übrigen gleich.
- **Differenzen:** Die Summe aller `difference` ist null, weil jeder Kostenbeitrag vollständig auf Personen
  verteilt wird (Soll wie Bezahlt).
- **Ausgleichsliste:** `SettlementPlanner` – größter Schuldner an größten Gläubiger, höchstens eine Überweisung
  weniger als Personen, Gleichstand nach Nutzer-Id. „Als bezahlt markieren“ ist eine Gegenbuchung als Ausgabe
  des Schuldners für den Empfänger; dadurch bleibt sie mit den Ausgleichsvorschlägen der Ausgaben verträglich.
- **Sparziel:** `remaining = paid ≥ paidShare ? open : share − paid`, nie negativ. **Monatsrate:** Sparziel durch
  die Anzahl der Monatsanfänge von heute bis zum Reisebeginn (heutiger Monat ausgenommen, Monatsanfang des
  Reisebeginns mitgezählt); bleibt kein ganzer Monat, die ganze Summe.

## Tests

- `CostSplitCalculatorTest` (Rechnung, Anteile, Fremdwährung, Zahler von außerhalb, Sparziel und Monatsrate),
  `CostSplitServiceTest` (fragt alle Quellen, Teilnehmer und Eckdaten ab).
- `CostSplitFlowIT` in `bootstrap` (gegen die laufende Anwendung): Anteile an einer Position und sofortige
  Wirkung, Ausgleichsliste über beide Quellen mit Gegenbuchung, Anteile nur für Teilnehmer, Sparvorschlag,
  Leserechte und 404 für Fremde.
