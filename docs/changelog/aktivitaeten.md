# Aktivitäten je Reisetag (#23)

Eine Reise hat jetzt einen **Tagesplan**: Ausflüge, Sehenswürdigkeiten, Restaurants – je Reisetag, mit oder ohne
Uhrzeit, mit Ort, Kosten und Buchungsstatus. Alles, was noch nicht festgelegt ist, steht als *Idee* unter dem
Programm des Tages und lässt sich in eine Reihenfolge bringen. Alle Mitreisenden sehen denselben Plan.

- **Anlegen:** `POST /api/v1/trips/{tripId}/activities` mit Titel (Pflicht) und Reisetag (Pflicht), optional
  Uhrzeit, Ort mit Koordinaten, Kategorie (Ausflug, Sehenswürdigkeit, Essen & Trinken, Kultur, Natur, Sport,
  Sonstiges), Kosten (Betrag, Währung, nur bei Fremdwährung ein selbst erfasster Kurs), Buchungsstatus (offen,
  gebucht, bezahlt), Link und Notizen. `GET` – wahlweise nur einen Tag mit `?on=YYYY-MM-DD` – lesen alle
  Teilnehmer, schreiben dürfen OWNER und EDITOR. Höchstens 200 Aktivitäten je Reise (409). Eine Aktivität einer
  anderen Reise gilt als nicht vorhanden (404).
- **Datum im Reisezeitraum:** Der Reisetag muss innerhalb des Reisezeitraums liegen, sonst 422 („Das Datum
  2026-08-20 liegt nicht im Reisezeitraum (2026-08-01 bis 2026-08-14).“). Hat die Reise noch keinen Zeitraum,
  kommt 409. Zeitraum und Reiserwährung liefert der neue Port `TripFacts` in `common` – `activities` hängt damit
  nicht am Modul `trips`.
- **Tagesplan und Reihenfolge:** `GET` liefert den Plan sortiert nach Tag, Uhrzeit, Folge und Anlage – Einträge
  mit Uhrzeit stehen nach der Uhrzeit, Ideen ohne Uhrzeit danach. `PUT …/activities/order` mit `{ date, ids }`
  speichert die Folge eines Tages; die Liste muss genau die Aktivitäten dieses Tages enthalten, sonst 422 („Die
  Reihenfolge passt nicht zu den Aktivitäten dieses Tages – bitte neu laden.“) – so überschreibt niemand eine
  veraltete Liste (ADR-0017).
- **Ändern und löschen:** `PUT …/activities/{activityId}` ersetzt die Details und behält den Anlegezeitpunkt;
  wechselt der Reisetag, kommt der Eintrag ans Ende des neuen Tages. Neuer Eintrag und Wechsel setzen die Position
  auf die höchste vergebene Position des Tages plus eins – nicht auf die Anzahl, denn nach dem Löschen eines
  mittleren Eintrags (0, 1, 2 → 0, 2) wäre die 2 sonst doppelt vergeben (Review zu PR #49). `DELETE` entfernt die
  Aktivität für alle (204). Mit der Reise entfallen auch ihre Aktivitäten (`TripDeleted`).
- **Reisezeitraum ändert sich später:** Aktivitäten, deren Tag nicht mehr im Reisezeitraum liegt, bleiben
  gespeichert – der Zeitraum einer Idee ändert sich oft. Die Übersicht listet sie gesondert als *Außerhalb des
  Reisezeitraums* (mit Bearbeiten und Löschen), statt sie unsichtbar liegen zu lassen; das Datum bleibt im
  Formular wählbar, bis es in den Zeitraum passt. Beim Ändern der Reisedaten und beim Reservieren eines anderen
  Zeitraums warnt ein Hinweis, wenn Einträge dadurch herausfallen („2 Aktivitäten liegen nach der Änderung
  außerhalb des Reisezeitraums …“); die Rückfrage für gebuchte und reservierte Reisen nennt die Zahl ebenfalls.
  Anlegen und Ändern bleiben auf den Zeitraum beschränkt (Review zu PR #49).
- **Kosten in Reiserwährung:** Die Antwort trägt `amountInTripCurrency`, gerechnet mit dem erfassten Kurs – es
  wird kein Kurs nachgeladen (ADR-0015). Fehlt der Kurs bei Fremdwährung, kommt 422 („Für Kosten in NOK fehlt der
  Kurs: 1 NOK = ? EUR.“); Kosten in Reiserwährung haben immer den Kurs 1. Die Übernahme als Kostenposition folgt
  mit #26.

**Frontend:** Der neue Bereich *Aktivitäten* ist die sechste Stelle der Reise-Navigation. Oben steht, wie viele
Aktivitäten geplant sind und wie viele Reisetage Programm haben; eine Tagesleiste wählt den Reisetag (mit Anzahl
je Tag). Die Liste des Tages zeigt die Uhrzeit links, Ideen mit der Marke *Idee* darunter, darunter *↑ Nach oben*
und *↓ Nach unten*; *Aktivität hinzufügen* öffnet ein Formular mit Titel, Reisetag, Uhrzeit, Ortssuche, Kategorie,
Kosten (Betrag, Währung, Kurs nur bei Fremdwährung), Status, Link und Notizen. Ein Tipp auf einen Eintrag öffnet
ihn zum Bearbeiten, *Löschen* fragt in einem Sheet nach. Betrachter sehen den Plan ohne Änderungen. axe meldet im
hellen und dunklen Modus keine Verstöße gegen WCAG 2.1 AA.

**Mock-API:** spiegelt alle Regeln für Entwicklung und Tests (`src/mock/mockApi.ts`, mit Beispielen für Portugal
und Norwegen – der Fjordkurs zu 4.500 NOK und Kurs 0,085 sind 382,50 EUR); die Hilfsfunktionen in
`src/lib/activities.ts` sind mit denselben Zahlen getestet wie die Integrationstests.

**Grenzen:** Der vollständige Tagesplan aus Unterkunft, Strecken und Aktivitäten folgt nach #20 und #21. Die
Übernahme aus einem Restaurantvorschlag ist mit #24 umgesetzt (ADR-0023): Das Frontend füllt aus dem Lokal die Eingabe
dieses Endpunkts – ohne Uhrzeit als Idee, mit Uhrzeit fest eingeplant, ohne Betrag; die Herkunft wird nicht
gespeichert. Aktivitäten lassen sich – wie Unterkünfte – nur online ändern.
