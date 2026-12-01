# 0020. Kostenverteilung als abgeleitete Rechnung über einen gemeinsamen Port

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-29
- **Entscheider:** DmnkEls

## Kontext

Wer trägt welche Kosten einer Reise? Bisher gibt es zwei getrennte Antworten: Das Modul `expenses` teilt
Ausgaben gleichmäßig unter den Beteiligten auf und schlägt Überweisungen vor („wer schuldet wem“); das Modul
`budget` kennt Kostenpositionen mit Zahlungen, aber keine Personen. Issue #27 verlangt beides zusammen: Anteile
je Kostenposition (gleichmäßig oder im Verhältnis, etwa 2 : 1 : 1), eine Sicht je Person (Soll, gezahlt, Differenz –
die Differenzen ergeben zusammen null), eine Ausgleichsliste über beide Quellen, cent-genau, und einen
Sparvorschlag je Person. Die Architekturregel verbietet `budget` und `expenses`, sich gegenseitig zu kennen.

## Entscheidung

1. **Verteilung ist ein Wertobjekt in `common`.** `SplitMode` (`EQUAL` oder `SHARES`) und `CostDistribution`
   (Gewichte je Teilnehmer, ganze Zahlen 1 bis 1000) beschreiben, wie *ein* Kostenbeitrag auf die Teilnehmer
   entfällt. Das Modul `budget` speichert sie an der Position (`split_mode`, Tabelle `budget.cost_item_shares`,
   Migration V1003). Das Modul `expenses` verteilt Ausgaben weiterhin gleichmäßig auf die Beteiligten – der Zahler
   trägt den Betrag zunächst voll.
2. **Die Rechnung wird abgeleitet, nicht gespeichert** – wie die Fristen (ADR-0019). Jedes Fachmodul mit Kosten
   implementiert den Port `CostSplitSource` (in `common`) und meldet seine Beiträge als `SplitCost` (Art, fachliche
   Id, Titel, Gesamtbetrag und bezahlter Betrag in Reiserwährung, wer bezahlt hat, Verteilung). Das Modul
   `costsplit` fragt bei jedem Lesen alle Quellen, die Teilnehmer (`TripAccess.participantIdsOf`) und die
   Eckdaten der Reise (`TripFacts`: Währung, Reisebeginn) ab und rechnet. Es hat keinen Datenbestand.
3. **Rechnung auf Cent** mit `Money.allocate(List<Integer>)`: jeder Teil ist `Betrag × Gewicht / Summe`
   abgerundet, die Rest-Cents gehen der Reihe nach an die ersten Teile mit Gewicht – ohne einen Cent zu verlieren.
   Je Person: `share` (Soll), `paidShare` (Anteil am bereits Bezahlten), `paid` (selbst gezahlt: Budget-Zahlungen
   über `paidBy` und Ausgaben), `open = share − paidShare`, `difference = paid − paidShare`. Die Summe aller
   Differenzen ist damit per Konstruktion null.
4. **Personen und Anteile.** Personenreihenfolge sind die Teilnehmer der Reise; Zahler außerhalb der
   Teilnehmerliste stehen am Ende (sie bekommen Geld zurück, tragen nichts). Anteile zählen nur für aktuelle
   Teilnehmer – ist jeder mit Anteil ausgetreten, teilen die Übrigen gleich. Fehlen zu `SHARES` die Zeilen, liest
   das Repository die Position als gleichmäßig.
5. **Ausgleichsliste** über alle Quellen mit dem gemeinsamen `SettlementPlanner` (in `common`): größter Schuldner
   an größten Gläubiger, höchstens eine Überweisung weniger als Personen, Gleichstand nach Id. „Als bezahlt
   markieren“ bleibt eine Gegenbuchung als Ausgabe des Schuldners für den Empfänger – damit steht sie in beiden
   Ansichten (Kosten und Ausgaben) und die bestehenden Ausgleichsvorschläge der Ausgaben bleiben gültig.
6. **Sparziel je Person:** was jemand noch aufbringen muss, ist das Offene plus ein noch auszugleichender Betrag:
   `remaining = paid ≥ paidShare ? open : share − paid` (wer weniger gezahlt hat als ihr Anteil am bereits
   Bezahlten, schuldet der Gruppe die Differenz; zurückliegendes muss niemand sparen). **Sparvorschlag:** das
   Sparziel in gleichen Raten auf die Monatsanfänge bis zum Reisebeginn (derselbe Maßstab wie das Modul
   `savings`); ohne Reisebeginn oder ohne Sparziel gibt es keine Rate. Es ist ein Vorschlag zum Ableiten – der
   Sparplan selbst bleibt Aufgabe des Moduls `savings`.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| A (gewählt): Ableitung über Port `CostSplitSource`, Verteilung als Wertobjekt in `common` | Eine Quelle der Wahrheit; eine Änderung an Position, Zahlung oder Ausgabe wirkt sofort; `budget` und `expenses` bleiben entkoppelt; cent-genau in einer Rechnung | Jedes Lesen fragt alle Quellen ab; Verteilung wird an der Position gespeichert, die Rechnung nicht |
| B: Kontostände je Person speichern und per Events nachführen | Direkte Abfrage, Verlauf | Zweite Kopie der Wahrheit: verpasste Events, Nacharbeiten bei Löschung und Rollenwechsel; Anteile ändern sich rückwirkend |
| C: Im Frontend aus Budget und Ausgaben zusammensetzen | Kein neues Modul | Rechnung je Client, kein gemeinsamer Ausgleich für Dritte (Web Push, künftige Sparpläne), Mock und Server können auseinanderlaufen |
| D: Verteilung ins Modul `expenses` ziehen | Ein Modul für alles mit Personen | `expenses` müsste die Positionen von `budget` kennen – bricht die Modulgrenze (ADR-0018) |

## Konsequenzen

- **Positiv:** Eine Änderung an einer Position, Zahlung oder Ausgabe ändert die Verteilung ohne weiteren Schritt;
  `costsplit` importiert kein Fachmodul; die Ausgleichsliste deckt beide Quellen mit einer Rechnung ab, und die
  Mock-Umgebung des Frontends rechnet mit demselben Algorithmus (`lib/costSplit.ts`).
- **Negativ / Risiken:** Die Regel „eine Position mit Anteilen braucht mindestens einen Anteil“ prüft nur die
  Anwendung (`CostItemRequest`, `BudgetService`), weil PostgreSQL in einem `CHECK` keine Unterabfrage erlaubt;
  fehlen Zeilen, fällt die Position auf gleichmäßig zurück. Der Sparvorschlag ist eine Ableitung aus dem heutigen
  Stand und berücksichtigt keine eigenen Sparziele – das bleibt `savings` vorbehalten.
- **Folgen:** Migration V1003 im Schema `budget`; Port `CostSplitSource` mit den Implementierungen
  `BudgetCostSplit` und `ExpensesCostSplit`; REST `GET /api/v1/trips/{tripId}/cost-split`;
  `ArchitectureRulesTest` prüft, dass `costsplit` nur `common` kennt; IT-Abdeckung durch `CostSplitFlowIT`.

## Referenzen

- Issue #27, Epic #14
- ADR-0018 (lose Bezüge), ADR-0019 (Ableitung über einen Port), ADR-0015 (keine nachgeladenen Kurse)
- `apps/backend/modules/costsplit/README.md`, `docs/changelog/kostenverteilung.md`
