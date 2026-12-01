# leave (Urlaubstage, #33)

Kontingent, Rest und Empfehlung für die Urlaubstage einer Person – plus die Urlaubskosten der möglichen Zeiträume
einer Reise. Das Modul speichert nur, was niemand anderes weiß: die Einstellungen je Jahr und eigene Einträge. Was
verplant ist, fragt es bei `trips` ab; die Feiertage bei `integrations`.

## Gespeichertes (Schema `leave`, Serie V14xx, `V1401`)

- `leave_settings` – (Nutzer, Jahr) → Urlaubstage im Jahr, Arbeitstage (ISO-Wochentage 1–7), Feiertagsregion
  (Bundesland-Kurzcode nach ISO 3166-2, leer = nur bundesweite Feiertage). Fehlt die Zeile, gilt der Standard
  (30 Urlaubstage, Montag bis Freitag, bundesweit) – die Antwort nennt das im Hinweis.
- `leave_entries` – (Nutzer, Tag) → `LEAVE` (ein Urlaubstag ohne Reise, zählt) oder `BLOCKED` (Sperrtag wie
  Betriebsschluss; kostet kein Kontingent, die Empfehlung legt dort keinen Block) mit Hinweis bis 500 Zeichen.
  Ein Tag je Person höchstens einmal.

## Abgeleitetes

- **Verplant:** `TripFacts.fixedTripsOf(userId)` – alle Reisen mit festem Zeitraum, deren Status nicht `IDEA` ist
  (reserviert, festgelegt, gebucht, archiviert). Jeder Arbeitstag im Zeitraum ist ein genommener Urlaubstag, Feiertage
  und Wochenende darin nicht. `remaining = Kontingent − Tage aus Reisen − LEAVE-Einträge`.
- **Feiertage:** `HolidayService` (integrations, Jollyday) über einen Zeitraum und je Jahr; ohne Daten wird weiter
  gerechnet, `holidaysAvailable=false` und ein Hinweis sagen es.

## Berechnung (`domain`, ohne Spring und Persistenz)

- `DayCalendar` – je Tag des Horizonts: Datum, Arbeitstag (Arbeitswoche des Jahres), Feiertag, verfügbar (nicht
  verplant, nicht gesperrt). Horizont: künftiges Jahr ab 1. Januar, laufendes Jahr ab heute, bis 31.12. des Folgejahres.
- `LeaveBlockRecommender.rank(calendar, maxLeaveDays, remainingByYear)` – Rangliste für einen Block: alle
  zusammenhängenden Blöcke bis zur Zahl an Urlaubstagen, geordnet nach den meisten freien Tagen, dann den wenigsten
  Urlaubstagen, dann den meisten genutzten Feiertagen, dann dem frühesten Beginn; bis zu `MAX_ALTERNATIVES` (8)
  nicht überlappende.
- `LeaveBlockRecommender.plan(calendar, maxLeaveDays, blocks, remainingByYear)` – Aufteilung auf 2 bis `MAX_BLOCKS`
  (4) Blöcke über eine dynamische Programmierung (Blockzahl × Kalenderende × verbrauchte Urlaubstage), Ziel:
  maximize freie Tage, bei Gleichstand wenigere Urlaubstage (Gewinn je Block `freie Tage · 4096 − Urlaubstage`).
- Ein Block über den Jahreswechsel zieht Urlaubstage aus beiden Jahren; was ein Jahr übrig hat, begrenzt die Suche.
  Brückentage sind Urlaubstage im Block direkt neben einem Feiertag.

## Rollen

Einstellungen und Einträge gehören allein dem Nutzer. `tripLeaveCost` verlangt das Leserecht auf die Reise
(`TripAccess.requireView`, sonst 404) und rechnet mit den Einstellungen **des Betrachters** – Kontingent und
Einträge anderer bleiben unsichtbar.

## API

- `GET    /api/v1/leave/years/{year}` – Einstellungen, verplante Reisen, Einträge, Summe, Hinweis
- `PUT    /api/v1/leave/years/{year}/settings` – `{ allowanceDays, workingDays, subdivision }`
- `GET    /api/v1/leave/years/{year}/entries` · `POST` (201, `{ date, kind, note }`) · `DELETE /api/v1/leave/entries/{id}` (204)
- `GET    /api/v1/leave/years/{year}/recommendations?days&blocks` – Vorschläge (`startDate`, `endDate`, `leaveDays`,
  `freeDays`, `freeDaysPerLeaveDay`, `holidaysUsed`, `holidays`, `bridgeDays`, `leaveDaysByYear`)
- `GET    /api/v1/leave/trips/{tripId}` – `{ workingDays, subdivision, fixedLeaveDays, periods[] }`

Ungültige Eingaben (Jahr, Kontingent, Arbeitstage, Region, Art, Datum, Hinweislänge, `days`, `blocks`) geben 422 mit
Nutzertext.
