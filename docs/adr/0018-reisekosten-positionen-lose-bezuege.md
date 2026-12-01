# 0018. Reisekosten als eigene Positionen mit losen Bezügen auf Fachobjekte

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-28
- **Entscheider:** DmnkEls

## Kontext

Bisher hing die Zahlungsbedingung (Anzahlung, Restzahlung) als Felder an der Reise. Das reicht nicht, wenn
Flug, Unterkunft, Mietwagen und Aktivitäten getrennt gebucht und teils schon bezahlt werden – und die
Fristenliste (#22) braucht die offenen Zahlungen je Position. Zugleich gilt die Architekturregel, dass
Fachmodule sich nicht kennen: `budget` darf `accommodation`, `itinerary` und `activities` nicht importieren.

## Entscheidung

1. Reisekosten sind **Positionen im Modul `budget`** (`CostItem`): Kategorie, Titel, Schätzung/Ist, Fremdwährung
   mit erfasstem Kurs und **geplante Zahlungen als Teil der Position** – kein eigenes Aggregat. Eine Position wird
   als Ganzes ersetzt, inklusive ihrer Zahlungen.
2. Der Bezug auf ein Fachobjekt ist ein **loser Verweis** (`referenceType` + `referenceId`) ohne Fremdschlüssel
   und ohne Import. Die Fachmodule bleiben Eigentümer ihrer Daten; `budget` kennt nur den Typ
   (`ACCOMMODATION`, `ROUTE`, `ACTIVITY`).
3. Die alte Zahlungsbedingung an der Reise wird **in Positionen migriert** (`V1002`, einmalig je Reise); die alten
   Spalten bleiben vorerst bestehen und werden in einem eigenen Schritt abgewählt (#71).
4. Fristen werden **abgeleitet, nicht gespeichert**: `BudgetDeadlines` sammelt die offenen Zahlungen über alle
   Positionen, früheste zuerst. Bezug einer Frist ist die Zahlung, nicht die Position – An- und Restzahlung
   derselben Position sind zwei Fristen.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| A (gewählt): Positionen in `budget`, Zahlungen als Teil der Position, lose Verweise | Eine Quelle für Summen und Fristen; Fachmodule bleiben entkoppelt; alle Regeln an einer Stelle testbar | Keine referenzielle Integrität; ein Verweis kann auf ein gelöschtes Fachobjekt zeigen (harmlos: Titel und Betrag liegen an der Position) |
| B: Zahlungen als eigenes Aggregat mit eigenem Endpunkt | Zahlungen unabhängig verwalten | Zwei Schreibwege; Konsistenz zwischen Betrag und Zahlungen müsste über Aggregatgrenzen gesichert werden; für #26 kein Bedarf |
| C: Zahlungsbedingung an der Reise behalten, nur um Kategorien erweitern | Wenig Änderung | Keine Zuordnung zu einzelnen Buchungen, keine je Position fälligen Beträge |
| D: Feste Kopplung per Fremdschlüssel an Unterkünfte und Aktivitäten | Datenbank garantiert Konsistenz | Verletzt die Modulgrenze; Ausgaben ohne Fachobjekt (z. B. Versicherung) wären nicht abbildbar |

## Konsequenzen

- **Positiv:** Budget, Kategorie-Summen und Fristen kommen aus einer Quelle; `budget` hat keine Abhängigkeit zu
  anderen Fachmodulen; Bestandsreisen behalten ihre Zahlungsbedingung als Position.
- **Negativ / Risiken:** Verweise werden nicht automatisch mitgelöscht – verschwindet ein Fachobjekt, bleibt die
  Position stehen. Die Migration legt pauschal eine Position je Reise an; eine feinere Aufteilung muss der Nutzer
  nachziehen.
- **Folgen:** Grenzen `CostItem.MAX_PAYMENTS` (20) und `BudgetService.MAX_COST_ITEMS_PER_TRIP` (200); die Spalten
  `deposit_*`/`balance_*` an `trips.trips` fallen später (eigene Migration plus Anpassung von Übersicht und
  Formular); IT-Abdeckung durch `BudgetFlowLocalIT`.

## Referenzen

- Issue #26, Epic #14
- ADR-0015 (Externe Datenquellen): kein nachgeladener Kurs – Fremdwährung braucht einen erfassten Kurs
- `apps/backend/modules/budget/README.md`, `docs/changelog/reisekosten.md`
