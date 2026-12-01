# Fristenliste je Reise und über alle Reisen (#22)

Eine Reise hat jetzt einen Bereich **Fristen**: alles, was bis zu einem bestimmten Tag erledigt sein muss –
An- und Restzahlung, Ende der kostenlosen Stornierung, Check-in, Boarding. Die Termine werden nicht gepflegt,
sondern kommen aus den Quellen: den Zahlungen der Reisekosten (#26), der gebuchten Unterkunft (#20) und den
Strecken (#21). Ändert sich dort etwas, ändert sich die Frist mit. Jede Zahlung steht genau einmal drin: An- und
Restzahlung einer Unterkunft sind Kostenpositionen im Budget und keine eigenen Fristen der Unterkunft.

- **Je Reise:** `GET /api/v1/trips/{tripId}/deadlines` liefert Bezugstag (`today`), die eingestellten
  Erinnerungs-Abstände und die Fristen nach Datum sortiert mit Status *offen*, *erledigt* oder *verpasst*
  (Frist vorbei und nicht erledigt). Jede Frist nennt Art, fachliche Id (`referenceId`), Titel, Datum und –
  bei Geld – den Betrag in Reiserwährung.
- **Arten:** `BUDGET_PAYMENT` (Zahlung einer Kostenposition, bezahlte mit `doneOn = paidOn`),
  `ACCOMMODATION_CANCELLATION` (`freeCancellationUntil`, Betrag = Gesamtpreis) und `ACCOMMODATION_CHECKIN`
  (Check-in-Tag, ohne Betrag) – nur gebuchte Optionen liefern Termine, nicht die in der Auswahl – sowie
  `ROUTE_BOARDING` (Abflugtag, nur Flüge). An- und Restzahlung einer Unterkunft sind keine eigenen Arten mehr
  (Review zu PR #56): sie sind Zahlungen im Budget und kommen als `BUDGET_PAYMENT`, damit nichts doppelt steht.
- **Über alle Reisen:** `GET /api/v1/deadlines` bündelt die Fristen nach Reise (`trips` mit `tripId`,
  `editable`, `deadlines`), die mit der frühesten offenen Frist zuerst; Reisen ohne Fristen fehlen. Gelesen werden
  nur die eigenen Reisen.
- **Häkchen:** `PUT …/deadlines/{kind}/{referenceId}` mit `{ "done": true | false }` setzt oder nimmt das
  Häkchen und liefert die Liste zurück (200). Was das Fachmodul selbst erledigt – eine bezahlte Zahlung –
  zeigt das Häkchen nur an (`doneBySource: true`); ein Eingriff gibt 422. Lesen dürfen alle Teilnehmer der Reise,
  schreiben nur OWNER und EDITOR (403); eine Frist, die es nicht (mehr) gibt, gilt als nicht gefunden (404).
- **Erinnerung:** `PUT …/deadlines/settings` mit `{ "daysBefore": [7, 2] }` – Abstände in Tagen vor der Frist,
  1 bis 365, höchstens 5, keine Doppelten; ungültig → 422 mit Nutzertext. Die Abstände gelten für alle Fristen der
  Reise; erledigte Fristen erinnern nicht. Standard ist 7 und 2 Tage vorher.
- **Erinnerungslauf:** Einmal täglich (08:10, `app.deadlines.reminder-cron`) löst das Modul `deadlines` für jede
  offene Frist, deren Abstand heute erreicht ist, ein `DeadlineReminderDue` aus – genau einmal je Frist und
  Abstand (Buchhaltung in derselben Transaktion wie der Outbox-Eintrag). Das Modul `notifications` legt daraus
  einen Eintrag im Benachrichtigungskanal der Reise an (`GET /api/v1/trips/{tripId}/notifications`) und stellt
  ihn per Web Push zu ([Web Push](web-push.md), #28).
- **Löschen einer Reise:** Häkchen, Abstände und Erinnerungsbuchhaltung verschwinden mit ihr
  (Ereignis `TripDeleted`).

**Frontend:** Der neue Tab *Fristen* je Reise zeigt drei Abschnitte – *Verpasst* (rot hervorgehoben), *Anstehend*
und *Erledigt* – je Zeile Art, Datum mit Relativangabe („in 5 Tagen“), Betrag und ein Häkchen; ein Tipp auf die
Zeile führt in den Bereich der Quelle (Kosten, Unterkunft, Strecken). Darunter steht die Erinnerung mit
*Ändern* im Auswahlfenster. Die Startseite hat einen neuen Einstieg *Fristen* mit derselben Liste für alle
Reisen, gruppiert nach Reise. Info-Kreise (#51) erklären den Bereich, die Erinnerung, das Häkchen und verpasste
Fristen. Im Mock-Modus (`VITE_AUTH_MODE=mock`) rechnen die Fristen aus den Beispieldaten des Mocks.

**Architektur:** ADR-0019 – Fristen werden über den Port `TripDeadlines` (common) abgeleitet; gespeichert wird nur
der Nutzerzustand (Schema `deadlines`, `V1101`). Der Tab ist der achte Bereich der Reise (nach *Strecken*, vor
*Packliste*); auf schmalen Bildschirmen läuft die Bereichsleiste zweizeilig (4 + 4).

**Tests:** `DeadlineServiceTest`, `ReminderSettingsTest`, `DeadlineReminderServiceTest`,
`AccommodationDeadlinesTest`, `ItineraryDeadlinesTest`, `BudgetDeadlines`-Fälle in `BudgetServiceTest`,
`DeadlineReminderHandlerTest`, `DeadlinesFlowLocalIT` (6 Abläufe), Frontend `lib/deadlines.test.ts`,
`components/DeadlineList.test.ts`, Mock-Tests in `mockApi.test.ts`, a11y-Seiten `/deadlines` und
`/trips/{id}/deadlines` (auch mit geöffnetem Erinnerungsfenster).

## Nacharbeit aus dem Review (PR #56)

- **Flyway:** `V901__init_notifications.sql` kollidierte mit `V901__init_activities.sql` aus #49; die Migration
  heißt jetzt `V1201__init_notifications.sql`, der Kommentar zur Nummerierung in `application.yml` nennt alle
  Serien (V9xx activities, V10xx budget, V11xx deadlines, V12xx notifications).
- **Stapel:** Der Zweig enthält #42 und #44 nicht mehr per Merge-Commit, sondern steht als eigener Commit auf
  `feat/info-tips` (dem Stapel aus #42, #44, #49, #52, #54); Konflikte gelöst in Budget-Service/-Tests (Semantik
  aus diesem PR: alle Zahlungen inkl. bezahlter mit Bezahltag, Bezug = Zahlungs-Id), `BudgetFlowIT` (neue Fälle
  aus #52 bleiben), Mock (Löschen einer Reise räumt auch Fristen-Häkchen und Abstände auf), a11y- und
  Screenshot-Listen. Beim Rebase geratene Stellen sind gleich mitkorrigiert: `activities` fehlte in der
  Flyway-Konfiguration (Flyway meldete „applied migration not resolved locally: 901“), im Mock-Test fehlte eine
  schließende Klammer, in `BudgetFlowIT` standen drei Zeilen einer Position, die es in diesem Ablauf nicht gibt.
- **Keine doppelten Zahlungsfristen:** `AccommodationDeadlines` meldet nur noch Storno und Check-in;
  `ACCOMMODATION_DEPOSIT`/`ACCOMMODATION_BALANCE` sind aus Backend, Erinnerungstext, Frontend (Typ, Kurztexte)
  und Mock entfernt. Grund: Mit #42 (Punkt 2) haben Unterkünfte keine Zahlungsfelder mehr – Zahlungen sind
  Kostenpositionen im Budget und kommen von dort, sonst stünde eine Anzahlung zweimal in der Liste.
- **`TripFacts.allTripIds()`** ist ab jetzt abstrakt (kein Default `List.of()` mehr): eine Implementierung ohne
  Override hätte den Erinnerungslauf still leer laufen lassen.
