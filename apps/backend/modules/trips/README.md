# trips (Bounded Context)

Verwaltet einen **Urlaub** (Trip): Zeitraum, Ziel, Status, Währung und Organisator.
Zahlungsbedingungen liegen seit #26/#71 nicht mehr an der Reise, sondern in den Kostenpositionen des
`budget`-Moduls; ein `paymentTerms`-Feld im PUT antwortet mit 422.

## Aggregat `Trip`

- Statusmodell (#15): `IDEA` → `RESERVED` → `PLANNED` → `BOOKED` → `ARCHIVED`. Ein Schritt zurück
  ist immer möglich (z. B. `RESERVED` → `IDEA`, `ARCHIVED` → `PLANNED`), Überspringen nicht.
- Regeln der Wechsel: reservieren und festlegen brauchen einen Zeitraum; buchen braucht mindestens
  eine Unterkunft oder Strecke (Port `TripBookingItems` in `common`; ihn füllen die Fachmodule – bisher
  die gebuchten Unterkunfts-Optionen aus #19, Strecken folgen mit #21).
- Beim Anlegen (`TripService.create`) laufen nach dem Eigentümer-Recht und vor dem Event **in derselben
  Transaktion** alle registrierten `TripStarter`-Ports aus `common` (`onStart(tripId, organizerId)`): Ein Modul
  kann die neue Reise vorbelegen – bisher `PackingTripStarter` aus #50 mit den Standard-Packlisten-Vorlagen des
  Organisators. Scheitert ein Starter, wird die Reise nicht angelegt (ADR-0026).
- Reservieren für einen Zeitraum (#18): `changeStatus(id, RESERVED, periodId)` wählt einen der gesammelten
  Zeiträume und macht ihn zum bevorzugten; ohne `periodId` gilt der bereits bevorzugte. `periodId` ist nur
  beim Reservieren erlaubt (sonst `IllegalArgumentException` → 422).
- Invarianten: `endDate` ≥ `startDate`; ab `RESERVED` braucht die Reise einen Zeitraum. Gebuchte
  Reisen bleiben bearbeitbar – nur der Zeitraum ist geschützt und lässt sich mit
  `confirmPeriodChange=true` bewusst ändern. Archivierte Reisen sind erst nach Reaktivieren offen.
- Alte Reisen werden per Migration `V105` zugeordnet: `DRAFT` → `IDEA`, `PUBLISHED` → `PLANNED`.
- Sammelt Events `TripCreated`, `TripStatusChanged`, `TripDeleted` (via `AggregateRoot`).
- Mögliche Zeiträume (#17): Ideen und reservierte Reisen sammeln Alternativen (`PeriodOption`, höchstens 12,
  gleiche Zeiträume nur einmal), genau einer darf bevorzugt sein. Bei `IDEA` entsprechen Start und Ende der
  Reise dem bevorzugten Zeitraum – bei `IDEA` ohne bevorzugten Zeitraum hat die Reise keinen Zeitraum, bei
  `RESERVED` muss immer genau einer bevorzugt sein (#18): Der bevorzugte lässt sich dann weder entfernen noch
  den Stern nehmen (`IllegalStateException` → 409). Ändern lassen sich die Möglichkeiten nur in `IDEA` und
  `RESERVED` (sonst `IllegalStateException` → 409). Beim Reservieren bleiben alle erhalten, mit dem Wechsel zu
  `PLANNED` werden sie gelöscht.

## Schichten (Ports & Adapters)

| Schicht | Typisches Element |
|---|---|
| `domain` | `Trip`, `TripStatus`, `TripRepository`, `TripPeriodOptionRepository` (Ports), `PeriodOption`, `event/*` |
| `application` | `TripService` (Use-Cases; ruft beim Anlegen die `TripStarter`-Ports aus `common` auf), `CreateTripCommand`, `UpdateTripCommand`, `TripNotFoundException`, `PeriodOptionNotFoundException`, `TripFactProvider` (implementiert den Port `TripFacts` aus `common`: Reiserwährung und Reisezeitraum für andere Module, Fallback EUR ohne Zeitraum), `TripWriteLockProvider` (implementiert den Port `TripWriteLock` aus `common`: sperrt die Zeile einer Reise bis zum Commit, damit Änderungen anderer Module an derselben Reise nacheinander laufen) |
| `infrastructure.persistence` | `TripEntity` (`@Table schema=trips`), `TripJpaRepository`, `TripRepositoryImpl`, `TripPeriodOptionEntity`, `TripPeriodOptionJpaRepository` (Adapter) |
| `interfaces.rest` | `TripController` (`/api/v1/trips`), DTO-Records, `TripDtoMapper` (MapStruct) |

## REST (M1, ungeschützt — Auth kommt M2)

| Methode | Pfad | Zweck |
|---|---|---|
| POST | `/api/v1/trips` | Trip anlegen (201 + Location) |
| GET | `/api/v1/trips` | alle auflisten |
| GET | `/api/v1/trips/{id}` | einzelner (404 bei fremder ID) |
| PUT | `/api/v1/trips/{id}` | aktualisieren (+ `confirmPeriodChange`; `paymentTerms` → 422, #71); ab `BOOKED` Zeitraum nur bestätigt |
| POST | `/api/v1/trips/{id}/status` | Status wechseln, Body `{ "status": "RESERVED", "periodId": "…" }` (`periodId` optional, nur beim Reservieren, sonst 422; fremder Zeitraum → 404); ungültiger Wechsel → 422, verletzte Invariante → 409 |
| POST | `/api/v1/trips/{id}/periods` | möglichen Zeitraum anlegen, Body `{ "startDate", "endDate", "preferred" }` (201 + Location); nur IDEA/RESERVED, sonst 409 |
| PUT | `/api/v1/trips/{id}/periods/{periodId}` | `{ "preferred": true }` macht den Zeitraum zum bevorzugten |
| DELETE | `/api/v1/trips/{id}/periods/{periodId}` | möglichen Zeitraum entfernen (204) |
| DELETE | `/api/v1/trips/{id}` | löschen (204) |

## Persistenz

- Eigenes Schema `trips` (schema-per-module).
- Flyway-Migrationen: `db/migration/trips/V101…V106` (`out-of-order`, siehe `application.yml`).
- Mögliche Zeiträume liegen in `trips.trip_period_options` (V106, `ON DELETE CASCADE`); ein partieller
  Unique-Index sichert ab, dass je Reise höchstens ein Zeitraum bevorzugt ist.
- Hibernate `ddl-auto=validate` (Schema gehört Flyway, nicht Hibernate).

## Events

`TripCreated` / `TripStatusChanged` / `TripDeleted` werden vom `TripService` nach dem Speichern gepullt und
über den `EventBus` veröffentlicht (Outbox, Zustellung prozessintern – ADR-0014).
