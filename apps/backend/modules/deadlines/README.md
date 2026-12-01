# deadlines (Fristenliste, #22)

Die Fristenliste einer Reise – und über alle Reisen hinweg (Startseite). Sie speichert **keine** Fristen: Bei jedem
Lesen fragt sie alle Implementierungen des common-Ports `TripDeadlines` ab (Budget: Zahlungen; Unterkünfte: Storno
und Check-in; Strecken: Boarding) und rechnet den Stand für heute aus. Ändert sich die Quelle, ändert sich die
Frist. An- und Restzahlung einer Unterkunft gibt es nur einmal – als Zahlung im Budget (Review zu PR #56).

Selbst merkt sich das Modul nur drei Dinge (Schema `deadlines`, Serie V11xx):

- `deadline_done` – Häkchen (Reise, Art, fachliche Id → Tag und wer),
- `reminder_offsets` – eingestellte Erinnerungs-Abstände je Reise (Standard 7 und 2 Tage),
- `reminder_sent` – welche Erinnerung für welche Frist schon ausgelöst wurde (genau einmal, auch bei Absturz).

## Erinnerungen

`DeadlineScheduler` läuft einmal täglich (08:10 `app.time-zone`, Standard Europe/Berlin) und nach dem Start;
`DeadlineReminderService.sendDue(today)` geht über alle Reisen (`TripFacts.allTripIds()`, im Port abstrakt – ohne
Vorgabe, damit niemand die Erinnerung still abschaltet), überspringt Reisen mit
vergangenem Enddatum und löst für jede **offene** Frist, deren Abstand heute einem eingestellten Abstand entspricht,
ein `DeadlineReminderDue` aus – Buchhaltung und Event in einer Transaktion (Transactional Outbox). Das Modul
`notifications` legt daraus einen Eintrag an; die Zustellung per Web Push kommt mit #28.

## Rollen

Lesen darf jeder Teilnehmer der Reise; Häkchen und Abstände ändern OWNER und EDITOR. Fristen, die das Fachmodul
selbst erledigt (bezahlte Zahlungen), zeigen das Häkchen nur an – ein Eingriff gibt 422.

## API

- `GET    /api/v1/trips/{tripId}/deadlines` – Liste (heute, Abstände, Fristen nach Datum)
- `GET    /api/v1/deadlines` – Fristen aller Reisen des Nutzers
- `PUT    /api/v1/trips/{tripId}/deadlines/{kind}/{referenceId}` – `{ "done": true | false }`
- `PUT    /api/v1/trips/{tripId}/deadlines/settings` – `{ "daysBefore": [7, 2] }`
