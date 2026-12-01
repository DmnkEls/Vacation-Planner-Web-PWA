# Mögliche Zeiträume und Kalender (#17)

Eine Idee hat oft mehrere Zeitfenster im Blick. Statt Start und Ende einer Idee immer wieder umzustellen,
sammelt eine Reise jetzt **mögliche Zeiträume** und hebt einen davon als bevorzugten hervor. Der neue
**Kalender** zeigt alle Reisen im Monatsbild – mit Wochenenden und den Feiertagen des eigenen Bundeslandes.

- **Sammeln:** `POST /api/v1/trips/{id}/periods` mit `{ "startDate", "endDate", "preferred" }` (201 + Location).
  Höchstens 12 Zeiträume je Reise, gleiche Zeiträume nur einmal, das Ende nie vor dem Start (422).
- **Bevorzugen und Entfernen:** `PUT …/periods/{periodId}` mit `{ "preferred": true }` macht einen Zeitraum
  zum bevorzugten – genau einer ist es je Reise, der bisherige verliert den Stern. `DELETE …/periods/{periodId}`
  entfernt eine Möglichkeit. OWNER und EDITOR dürfen, VIEWER nicht (403).
- **Bezug zur Reise:** Bei einer **Idee** entsprechen Start und Ende der Reise dem bevorzugten Zeitraum; ohne
  bevorzugten Zeitraum hat die Idee keinen Zeitraum. Ändern lassen sich die Möglichkeiten nur bei *Idee* und
  *Reserviert*, danach antwortet das Backend mit 409. Beim Reservieren bleiben alle Zeiträume als Alternativen,
  mit dem Wechsel zu *Festgelegt* werden sie gelöscht.
- **Feiertage:** `GET /api/v1/holidays?from=…&to=…&subdivision=nw` liefert die gesetzlichen Feiertage aus
  Jollyday (kein API-Key, keine Netzwerkanfrage) – bundesweit oder nach Bundesland.
- **Kalender (Frontend):** neue Seite `/calendar`, Einstieg über die Trip-Übersicht. Wochenenden und Feiertage
  sind markiert; mögliche Zeiträume erscheinen gestrichelt (der bevorzugte mit Füllung), reservierte hell,
  festgelegte und gebuchte voll. Der Monat fasst zusammen, wie viele Tage fest vergeben sind und wie lang der
  längste freie Block ist – in Kalendertagen und in Urlaubstagen (Werktage Mo–Fr ohne Feiertage). Ideen zählen
  nicht als belegt. Die Kalenderrechnung liegt ohne Vue-Abhängigkeit in `lib/calendar.ts` (Vitest).
- **Bundesland:** Die Auswahl wird im Browser gespeichert (Standard Nordrhein-Westfalen). Sind die Feiertage
  gerade nicht erreichbar, rechnet der Kalender ohne sie.
- **Zeiträume pflegen:** in der Übersicht einer Idee oder reservierten Reise („Mögliche Zeiträume“): Der Stern
  setzt den bevorzugten, ✕ entfernt, „Neuer Zeitraum“ fügt hinzu. Der erste hinzugefügte Zeitraum wird direkt
  bevorzugt.
- **Migration `V106`** (out-of-order): Tabelle `trips.trip_period_options` mit partieller Unique-Index für den
  bevorzugten Zeitraum.

**Umstellung für Api-Clients:** `TripResponse` hat das neue Feld `periods` (leer ab *Festgelegt*), und
`POST /api/v1/trips` legt bei mitgegebenem Zeitraum automatisch die bevorzugte Möglichkeit an.

## Nachtrag: „Heute“ auf einer Nachbarzelle des angezeigten Monats (#68)
Der Kalender zeigt den Monat der nächsten Reise. Fällt der heutige Tag auf eine der grauen Nachbarzellen dieses
Monatsrasters (an jedem Monatsende, an dem der 1. des Folgemonats kein Montag ist), lag die graue Regel für
Nachbarzahlen hinter der Regel für „Heute“ – die Tageszahl stand mit 1,35:1 auf dem blauen Kreis und war kaum zu
lesen. Jetzt gewinnt „Heute“ immer: weiße Zahl auf blauem Kreis, unabhängig vom angezeigten Monat.
`scripts/a11y.mjs` prüft den Fall mit fester Uhrzeit (31. Dezember: Das Januarraster beginnt am 28. Dezember) und
wartet auf genau diese Zelle, damit das Szenario nicht still übersprungen wird.
