# Urlaubstage (#33)

Die neue Seite **Urlaubstage** zeigt je Jahr, wie viele Urlaubstage noch übrig sind, wo sie schon stecken und in
welchen Blöcken man sie am besten nimmt – mit Wochenenden, Feiertagen der eigenen Region und Brückentagen. Ein Einstieg
dafür liegt auf der Reiseübersicht unter den Fristen.

- **Einstellungen je Jahr:** `PUT /api/v1/leave/years/{year}/settings` mit
  `{ "allowanceDays": 30, "workingDays": [1, 2, 3, 4, 5], "subdivision": "nw" }` – Urlaubstage im Jahr, Arbeitstage
  (1 = Montag … 7 = Sonntag, mindestens einer) und Feiertagsregion (Bundesland-Kurzcode nach ISO 3166-2, `null` =
  nur bundesweite Feiertage). Fehlt die Einstellung, gilt der Standard 30 Tage, Montag bis Freitag, bundesweit, und
  die Antwort sagt das mit einem Hinweis. Kontingent 0–366, Jahr 2000–2100; alles andere gibt 422 mit Nutzertext.
- **Jahresübersicht:** `GET /api/v1/leave/years/{year}` liefert Einstellungen, die verplanten Reisen (Titel,
  Zeitraum, Urlaubstage), die eigenen Einträge und die Summe `{ allowanceDays, fromTrips, ownEntries, plannedTotal,
  remaining }`. **Verplant ist abgeleitet:** jede Reise mit festem Zeitraum zählt, sofern sie nicht mehr nur Idee ist
  (reserviert, festgelegt, gebucht, archiviert); Ideen mit Zeitraum zählen nicht. Verschiebt oder löscht man die
  Reise, stimmt das Restkontingent sofort.
- **Eigene Einträge:** `GET`/`POST /api/v1/leave/years/{year}/entries` mit `{ "date", "kind": "LEAVE" | "BLOCKED",
  "note" }` (Hinweis bis 500 Zeichen), `DELETE /api/v1/leave/entries/{id}` (204). Ein `LEAVE`-Eintrag ist ein
  Urlaubstag ohne Reise und zählt; ein `BLOCKED`-Eintrag (Betriebsschluss, Projektabschluss) kostet kein Kontingent,
  die Empfehlung legt dort aber keinen Block. Ein Tag je Person höchstens einmal; Einträge sind privat.
- **Empfehlung:** `GET /api/v1/leave/years/{year}/recommendations?days=5&blocks=1`. Ohne `days` wird das
  Restkontingent verteilt, ohne `blocks` gibt es einen Block mit bis zu 8 Alternativen. Jeder Vorschlag nennt
  Zeitraum, Urlaubstage, freie Tage, freie Tage je Urlaubstag, genutzte Feiertage (mit Namen und Datum), Brückentage
  (genommene Arbeitstage direkt neben einem Feiertag) und die Verteilung über den Jahreswechsel. Ordnung: die meisten
  freien Tage, dann die wenigsten Urlaubstage, dann die meisten genutzten Feiertage, dann der früheste Beginn.
  Mit 2 bis 4 Blöcken wird das Budget optimal auf nicht überlappende Blöcke verteilt. Sperrtage und verplante Tage
  bleiben außen vor; der Horizont reicht bis zum Ende des Folgejahres. Sind keine Feiertagdaten verfügbar, rechnet
  die Empfehlung ohne Feiertage weiter und sagt es in einem Hinweis.
- **Urlaubskosten je Reise:** `GET /api/v1/leave/trips/{tripId}` (Leserecht nötig, sonst 404) zeigt für jeden
  möglichen Zeitraum (#17) die Urlaubstage und markiert den sparsamsten; bei festem Zeitraum stehen dessen Kosten in
  `fixedLeaveDays`. **Gerechnet wird mit den Einstellungen des Betrachters** – Kontingent und Einträge der anderen
  bleiben unsichtbar. Ohne Einstellungen gelten auch hier 30 Tage, Montag bis Freitag, bundesweit.

**Frontend:** Die Seite *Urlaubstage* (Jahreswechsel oben) zeigt Restkontingent, aufgeschlüsselt nach Reisen und
eigenen Einträgen, die geplanten Reisen, die Einträge (hinzufügen, löschen) und die Empfehlung – Wunschzahl und
Blockzahl lassen sich ändern, die Vorschläge kommen nummeriert mit Zeitraum, Preis, Ertrag und Erklärung. Einstellungen
und Eintrag öffnen als Auswahlfenster; das Formular prüft dieselben Regeln wie das Backend und zeigt die Meldung des
Backends, wenn es doch einmal ablehnt. Die Übersicht einer Reise zeigt unter den möglichen Zeiträumen die Urlaubstage
je Zeitraum mit „sparsamster Zeitraum". Alle Texte sind auf Deutsch, Knöpfe tragen `aria-pressed`, die Vorschlagsliste
ist eine beschriftete Liste.

**Mock-API:** spiegelt alle Regeln für Entwicklung und Tests (`src/mock/mockLeave.ts` in `src/mock/mockApi.ts`).

**Architektur:** Eigenes Modul `leave` (Schema `leave`, `V1401`) mit `DayCalendar` und `LeaveBlockRecommender` als
reiner Berechnung; Feiertage über den Port aus `integrations`, Reisen über den common-Port `TripFacts`
(ADR-0025, [Modul-README](../../apps/backend/modules/leave/README.md)).
