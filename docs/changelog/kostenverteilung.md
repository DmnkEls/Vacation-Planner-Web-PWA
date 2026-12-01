# Kosten verteilen: Anteile an Positionen und „Wer trägt was“ (#27)

Die Seite **Kosten** einer Reise hat jetzt den Bereich **Wer trägt was**: je Person, was sie der Gruppe nach
Soll zahlen müsste, was sie schon gezahlt hat, was offen bleibt und wie die Differenz aussieht – und darunter
**So gleicht ihr aus** als eine Liste für alles, Kostenpositionen (#26) und Ausgaben (Modul `expenses`) zusammen.
Die Rechnung wird aus den Quellen abgeleitet (ADR-0020): Eine Änderung an einer Position, Zahlung oder Ausgabe
wirkt sofort auf alle Summen.

- **Anteile je Kostenposition:** Im Formular einer Position wählt man **Gleichmäßig auf alle** (Standard) oder
  **Mit Anteilen** und setzt je Teilnehmer eine ganze Zahl von 1 bis 1000 – die Anteile verhalten sich zueinander
  (2 : 1 heißt, die eine Person trägt zwei Drittel), ohne Anteil trägt eine Person nichts von der Position. Rechts
  neben jedem Teilnehmer steht sofort, welcher Betrag bei den aktuellen Eingaben auf sie entfällt. In der Liste
  zeigt die Position ihre Verteilung (`gleichmäßig` oder `Anteile 2 : 1 : 0`). Anteile dürfen nur Teilnehmer der
  Reise tragen (422 mit Nutzertext), mindestens einer braucht einen Anteil, ein Teilnehmer nur einen; die
  Feldvalidierung (Gewicht außerhalb 1 bis 1000, doppelte Id) meldet 400.
- **Sicht je Person** (`GET /api/v1/trips/{tripId}/cost-split`): Währung, Bezugstag (`today`) und je Person
  `userId`, `share` (Soll), `paid` (selbst gezahlt: Budget-Zahlungen über „bezahlt von“ und Ausgaben), `open`,
  `difference = paid − Anteil am bereits Bezahlten` (positiv: bekommt Geld zurück, negativ: zahlt ein – die Summe
  aller Differenzen ist null), dazu `savingsTarget`, `savingsRate` und `savingsDeadline` für den Sparvorschlag.
  Lesen dürfen alle Teilnehmer der Reise; wer nicht dabei ist, bekommt 404. Schreiben gibt es hier nicht – die
  Anteile stehen an den Positionen, die Ausgaben bleiben Ausgaben.
- **Sparvorschlag je Person:** Das Sparziel ist, was jemand noch aufbringen muss: das Offene plus ein noch
  auszugleichender Betrag (wer weniger gezahlt hat als ihr Anteil am bereits Bezahlten, schuldet der Gruppe die
  Differenz). Bereits Gezahltes muss nicht mehr gespart werden, zurückliegendes auch nicht. Der Vorschlag teilt
  das Sparziel in gleiche Raten auf die Monatsanfänge bis zum Reisebeginn; ohne Reisebeginn oder ohne Sparziel
  gibt es keine Rate (`savingsRate = null`). Es ist ein Vorschlag – der Sparplan selbst bleibt beim Modul
  `savings`.
- **Ausgleichsliste:** `transfers` (je `from`, `to`, `amount`) ist der gemeinsame Vorschlag über alle Quellen –
  größter Schuldner an größten Gläubiger, so wenige Überweisungen wie möglich. Bei Reisen nur mit Ausgaben ist sie
  identisch zu den bisherigen Ausgleichsvorschlägen der Ausgaben (`GET …/expenses/settlements`), die unverändert
  weiter gelten. **Bezahlt** trägt eine Überweisung als Ausgabe des Schuldners für den Empfänger ein; die Liste
  wird danach kürzer.
- **Fremdwährung:** Positionen in anderer Währung zählen mit ihrem Kurs in Reiserwährung (ADR-0015, kein
  nachgeladener Kurs); alle Summen stehen in Reiserwährung, cent-genau.
- **Grenzen:** höchstens 50 Anteile je Position.

Technisch: Die Verteilung ist ein Wertobjekt in `common` (`SplitMode`, `CostDistribution`) und wird vom Modul
`budget` an der Position gespeichert (`V1003`, Tabellen `budget.cost_items.split_mode` und
`budget.cost_item_shares`). Das neue Modul `costsplit` fragt bei jedem Lesen alle `CostSplitSource`-Ports ab
(`BudgetCostSplit`, `ExpensesCostSplit`), die Teilnehmer und die Eckdaten der Reise – ohne eigenen Datenbestand.

Nachtrag zum Rebase auf den Stapel aus #20, #21, #23, #26, #51 und #22: keine inhaltliche Änderung. Die Regeln aus
dem Review zu PR #52 gelten weiter – neue Positionen erhalten die höchste vergebene Position + 1, die Zahlungen
stehen nach Datum, dann Id; die Anteile kommen bei jedem Laden mit. Der Positionstest aus #52 räumt seine
Testpositionen wieder weg, weil „Wer trägt was“ sonst mit 20 € mehr rechnet.
