# trips (Bounded Context)

Verwaltet einen **Urlaub** (Trip): Zeitraum, Ziel, Status, Währung, Organisator und
**Zahlungsbedingungen** (Anzahlung/Restzahlung) als Wertobjekt.

## Aggregat `Trip`

- Statusmodell (#15): `IDEA` → `RESERVED` → `PLANNED` → `BOOKED` → `ARCHIVED`. Ein Schritt zurück
  ist immer möglich (z. B. `RESERVED` → `IDEA`, `ARCHIVED` → `PLANNED`), Überspringen nicht.
- Regeln der Wechsel: reservieren und festlegen brauchen einen Zeitraum; buchen braucht mindestens
  eine Unterkunft oder Strecke (Port `TripBookingItems`, befüllt von den Modulen #20/#21).
- Invarianten: `endDate` ≥ `startDate`; ab `RESERVED` braucht die Reise einen Zeitraum. Gebuchte
  Reisen bleiben bearbeitbar – nur der Zeitraum ist geschützt und lässt sich mit
  `confirmPeriodChange=true` bewusst ändern. Archivierte Reisen sind erst nach Reaktivieren offen.
- Alte Reisen werden per Migration `V105` zugeordnet: `DRAFT` → `IDEA`, `PUBLISHED` → `PLANNED`.
- Sammelt Events `TripCreated`, `TripStatusChanged`, `TripDeleted` (via `AggregateRoot`).

## Schichten (Ports & Adapters)

| Schicht | Typisches Element |
|---|---|
| `domain` | `Trip`, `TripStatus`, `PaymentTerms`, `TripRepository` + `TripBookingItems` (Ports), `event/*` |
| `application` | `TripService` (Use-Cases), `CreateTripCommand`, `UpdateTripCommand`, `TripNotFoundException` |
| `infrastructure.persistence` | `TripEntity` (`@Table schema=trips`), `PaymentTermsEmbeddable`, `TripJpaRepository`, `TripRepositoryImpl` (Adapter) |
| `interfaces.rest` | `TripController` (`/api/v1/trips`), DTO-Records, `TripDtoMapper` (MapStruct) |

## REST (M1, ungeschützt — Auth kommt M2)

| Methode | Pfad | Zweck |
|---|---|---|
| POST | `/api/v1/trips` | Trip anlegen (201 + Location) |
| GET | `/api/v1/trips` | alle auflisten |
| GET | `/api/v1/trips/{id}` | einzelner (404 bei fremder ID) |
| PUT | `/api/v1/trips/{id}` | aktualisieren (+ PaymentTerms, `confirmPeriodChange`); ab `BOOKED` Zeitraum nur bestätigt |
| POST | `/api/v1/trips/{id}/status` | Status wechseln, Body `{ "status": "RESERVED" }`; ungültiger Wechsel → 422 |
| DELETE | `/api/v1/trips/{id}` | löschen (204) |

## Persistenz

- Eigenes Schema `trips` (schema-per-module).
- Flyway-Migrationen: `db/migration/trips/V101…V105` (`out-of-order`, siehe `application.yml`).
- Hibernate `ddl-auto=validate` (Schema gehört Flyway, nicht Hibernate).

## Events

`TripCreated` / `TripStatusChanged` / `TripDeleted` werden vom `TripService` nach dem Speichern gepullt und
über den `EventBus` veröffentlicht (Outbox, Zustellung prozessintern – ADR-0014).
