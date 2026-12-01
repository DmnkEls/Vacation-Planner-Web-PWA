# Reisekosten je Position mit Zahlungen und Fristen (#26)

Eine Reise hat jetzt **Reisekosten**: Jede Ausgabe – Unterkunft, Flug, Mietwagen, Kurs – ist eine Position mit
Kategorie, Titel, geschätztem Betrag und, sobald bekannt, dem tatsächlichen Betrag, dazu eine Liste geplanter
Zahlungen mit Fälligkeitsdatum. Daraus entsteht das Budget der Reise aus dem, was tatsächlich ansteht: pro
Kategorie und insgesamt als *Geschätzt · Gebucht · Gesamt · Bezahlt · Offen*, alles in Reiserwährung. Die offenen
Zahlungen aller Positionen bilden die **Fristenliste**, früheste zuerst.
- **Lesen:** `GET /api/v1/trips/{tripId}/budget` liefert die Positionen samt Zahlungen, die Summen insgesamt
  (`total`) und je Kategorie (`categories`). `total.total` ist, was zählt: der Ist-Betrag, sobald einer erfasst
  ist, sonst die Schätzung; `open` ist die Differenz zu `paid`.
- **Anlegen und ersetzen:** `POST …/budget/items` (201), `PUT …/budget/items/{itemId}` ersetzt eine Position
  samt ihren Zahlungen als Ganzes, `DELETE …/budget/items/{itemId}` entfernt sie (204). Lesen dürfen alle
  Teilnehmer, schreiben nur OWNER und EDITOR. Höchstens 200 Positionen je Reise und 20 Zahlungen je Position
  (409). Eine Position einer anderen Reise gilt als nicht vorhanden (404).
- **Zahlungen:** `payments` mit Fälligkeitsdatum und Betrag, in Fälligkeitsreihenfolge (Datum, dann Id); `paidOn` und
  `paidBy` kennzeichnen eine bezahlte Zahlung. `nextDueDate` und `nextDueAmountInTripCurrency` nennen die nächste
  offene Zahlung der Position. Die Fristenliste (#22) bezieht sich auf die **Zahlung**, nicht die Position – An- und
  Restzahlung derselben Position sind zwei Fristen (Review zu PR #52).
- **Fremdwährung:** Betrag in beliebiger Währung mit selbst erfasstem Kurs; alle Summen stehen zusätzlich in
  Reiserwährung (`…InTripCurrency`). Ohne Kurs bei Fremdwährung kommt 422 – es wird kein Kurs nachgeladen
  (ADR-0015).
- **Bezug auf Fachobjekte:** optional `referenceType` (`ACCOMMODATION`, `ROUTE`, `ACTIVITY`) und `referenceId`,
  als loser Verweis – Unterkunft, Strecke und Aktivität bleiben bei ihren Modulen (ADR-0018).
- **Fehler als Problem+JSON (422):** Fremdwährung ohne Kurs, Bezug ohne Id, weder Schätzung noch Ist-Betrag,
  „gebucht von“ einem Nicht-Teilnehmer der Reise, unbekannte Zahlungs-Id.
- **Löschen einer Reise:** Ihre Positionen und Zahlungen verschwinden mit ihr (Ereignis `TripDeleted`).
- **Bestandsreisen:** Eine Reise mit alter Zahlungsbedingung (An- oder Restzahlung) bekommt einmalig eine
  Position „Veranstalter (aus der Zahlungsbedingung übernommen)“ in Reiserwährung; Beträge mit Fälligkeit werden
  zu offenen Zahlungen, denn ob schon gezahlt wurde, hat die alte Bedingung nicht erfasst.
- **Alte Zahlungsbedingung abgebaut (#71):** Die fünf Spalten an der Reise sind mit `V1004` entfernt; die API
  trägt kein `paymentTerms` mehr (Antwort und PUT), das Formular reicht nichts mehr durch. Ein veraltetes
  Frontend, das das Feld noch mitschickt, bekommt 422 als ProblemDetail statt eines unbemerkten Verwurfs.
- **Reihenfolge der Positionen:** Neue Positionen erhalten die höchste vergebene Position + 1 (0 bei leerer Reise).
  Die Anzahl hätte nach dem Löschen einer mittleren Position eine schon vergebene Position doppelt vergeben
  (Review zu PR #52); Mock-API rechnet identisch.
- **Fremdwährung, bezahlt und offen:** Zahlungen werden in der Währung der Position summiert und einmal
  umgerechnet. Einzeln gerundet blieb bei zwei Teilzahlungen, die zusammen den Betrag ergeben, sonst ein Cent offen
  (Review zu PR #52: 10,06 + 10,06 USD × 0,9 = 18,11 EUR statt 9,05 + 9,05 = 18,10).
- **Reisewährung:** kommt über `TripFacts` aus `common` (mit #42 eingeführt; `TripCurrencies` gibt es nicht mehr).

**Frontend:** Der neue Tab *Kosten* zeigt pro Reise eine Karte (bezahlt / offen), die Summen je Kategorie und die
Liste der Positionen mit nächster Fälligkeit und einer *Bezahlt*-Schaltfläche für die nächste offene Zahlung.
*Position hinzufügen* und *Bearbeiten* öffnen ein Formular für Kategorie, Titel, Betrag (Schätzung oder Ist),
Währung mit Kursfeld nur bei Fremdwährung und geplante Zahlungen. Die Reiseübersicht listet die offenen Zahlungen
mit *Bezahlt*. Die Regeln sind in `src/lib/budget.ts` gespiegelt. vue-tsc ist sauber, 76 Unit-Tests laufen grün,
der Build ebenfalls; axe meldet im hellen und dunklen Modus keine Verstöße gegen WCAG 2.1 AA, auch im geöffneten
Formular.

**Mock-API:** `src/mock/mockApi.ts` stellt den Budget-Endpunkt für Entwicklung und Tests ohne Backend bereit.

**Tests:** `BudgetFlowLocalIT` prüft den Fluss gegen die lokale Datenbank (Summen, Fristen inkl. übersprungener
bezahlter Zahlungen, Ersetzen als Ganzes, Validierung, Grenzen, Zugriffsschutz, Löschen über das Ereignis,
Migration); `CostItemRepositoryImplTest` deckt das Speichern mit ersetzten Zahlungen ab; `budget.test.ts` und
`format.test.ts` die Frontend-Logik.
