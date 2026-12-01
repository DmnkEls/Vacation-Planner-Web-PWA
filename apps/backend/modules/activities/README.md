# activities (Bounded Context)

Aktivitäten je Reisetag mit Tagesplan (#23). Siehe Changelog `docs/changelog/aktivitaeten.md`.

- `domain`: `Activity` (Reisetag, Uhrzeit, Titel, Ort mit Koordinaten, `ActivityCategory`, `ActivityCost`,
  `BookingStatus`, Link, Notizen, `position`), die Preisrechnung `ActivityCost` und der Port
  `ActivityRepository`.
- `application`: `ActivityService` (Zeitraumprüfung, Limit, Anlegen, Ändern, Umsortieren);
  `TripDeletedHandler` räumt bei `TripDeleted` auf.
- `infrastructure`: JPA-Entity im Schema `activities`, Migrationen `V9xx`.
- `interfaces`: REST unter `/api/v1/trips/{tripId}/activities`.

Regeln:

- Lesen dürfen alle Teilnehmer, schreiben OWNER und EDITOR (geprüft über `TripAccess`). Jeder Aufruf nennt die
  `tripId` – eine Aktivität einer anderen Reise gilt als nicht vorhanden.
- Das Datum muss im Reisezeitraum liegen (422); hat die Reise keinen Zeitraum, kommt 409. Zeitraum und
  Reiserwährung liefert der Port `TripFacts` in `common` – `activities` kennt `trips` nicht (ADR-0002).
- Kosten in Fremdwährung brauchen einen erfassten Kurs (kein Kursabruf, ADR-0015); gerechnet wird in
  Reiserwährung (`amountInTripCurrency`).
- Die Folge eines Tages wird als ganze Liste gespeichert (ADR-0017): Einträge mit Uhrzeit stehen nach der
  Uhrzeit vorab, Ideen ohne Uhrzeit danach in der gespeicherten Folge.
- Höchstens 200 Aktivitäten je Reise.
- Einträge können aus der Restaurant-Liste (#24) übernommen werden: Das Frontend füllt daraus die Eingabe
  `POST /api/v1/trips/{tripId}/activities` (Kategorie `FOOD`, ohne Betrag, Adresse und Öffnungszeiten in den
  Notizen; ADR-0023). Das Modul kennt die Herkunft nicht – der Eintrag ist ein ganz normaler.
- Tabellen: unverändert `V901__init_activities.sql` – dieser Schritt legt keine Tabellen an.
