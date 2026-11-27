# Statusmodell für Reisen (#15)

Reisen durchlaufen einen Lebenszyklus: **Idee → Reserviert → Festgelegt → Gebucht → Archiviert**.
Das frühere Modell „Entwurf / veröffentlicht" ist damit ersetzt.

- **Übergänge:** immer nur einen Schritt vor oder zurück, Überspringen geht nicht. Voraussetzungen
  prüft das Aggregat (`Trip#moveTo`): Reservieren braucht einen Zeitraum, Buchen mindestens eine
  Unterkunft oder Strecke (Port `TripBookingItems`, befüllt von den Modulen Unterkünfte und
  An-/Abreise). Ungültige Wechsel antworten mit 422 (ProblemDetail).
- **Status wechseln:** `POST /api/v1/trips/{id}/status` mit `{ "status": "…" }`; OWNER und EDITOR
  dürfen, VIEWER nicht (403). `POST …/publish` und das Event `TripPublished` entfallen, stattdessen
  gibt es `TripStatusChanged`.
- **Gebuchte Reisen bleiben bearbeitbar** – Teilnehmer, Packliste, Ausgaben und alle Stammdaten.
  Nur der Zeitraum ist geschützt: Ändern ohne `confirmPeriodChange: true` lehnt das Backend mit 422 ab,
  das Frontend fragt nach.
- **Archivierte Reisen** sind schreibgeschützt, bis sie reaktiviert werden.
- **Frontend:** Status-Chip in Übersicht und Trip-Kopf, Filter nach Status in der Übersicht, Wechsel
  über das Trip-Menü (Sheet). Schritte zurück und Archivieren fragen nach. `lib/tripStatus.ts` hält
  Kette, Beschriftungen und Rückfragen vor.
- **Migration `V105`** (out-of-order, siehe `application.yml`): `DRAFT` wird `IDEA`, `PUBLISHED` wird
  `PLANNED`; ein Check-Constraint `chk_trips_status` sichert die zulässigen Werte ab.

**Umstellung für Api-Clients:** `status` liefert die fünf neuen Werte, `PUT /api/v1/trips/{id}` kennt
das optionale Feld `confirmPeriodChange`, der Pfad `/publish` ist entfernt.
